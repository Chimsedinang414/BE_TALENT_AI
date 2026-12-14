"""Copy a stopped Jobs projection to a new index, preserving external WAL versions.

Uses only Python's standard library. Credentials come from the process environment;
never loads .env or changes source documents/settings, aliases, Kafka offsets or databases.
"""

import argparse
import json
import os
import re
import unicodedata
import urllib.error
import urllib.parse
import urllib.request


class MigrationError(Exception):
    pass


def fold(value):
    if value is None:
        return None
    return "".join(
        char for char in unicodedata.normalize("NFD", value)
        if not unicodedata.category(char).startswith("M")
    ).lower().replace("đ", "d")


def enrich(document):
    # Physical-delete tombstones must stay tombstones, with their WAL LSN intact.
    if "title" in document:
        document["searchTitle"] = fold(document.get("title"))
        document["searchDescription"] = fold(document.get("description"))
        document["searchSkills"] = [fold(skill) for skill in document["model"]["skills"]]
        # Projections predating hot jobs lack primitive isHot fields required by
        # the current response records. Use stored policy fields, never invent a grant.
        if document.get("isHot") is None:
            document["isHot"] = False
        for field in ("data", "publicData", "summary"):
            response = document["model"].get(field)
            if isinstance(response, dict) and response.get("isHot") is None:
                response["isHot"] = document["isHot"]
                response.setdefault("hotUntil", document.get("hotUntil"))
    return document


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *args, **kwargs):
        return None


class Elastic:
    def __init__(self, url, api_key):
        parsed = urllib.parse.urlsplit(url)
        if (parsed.scheme not in ("http", "https") or not parsed.hostname
                or parsed.username or parsed.password or parsed.query or parsed.fragment):
            raise MigrationError("Use an HTTP(S) URL without embedded credentials or query parameters")
        self.url = url.rstrip("/")
        self.api_key = api_key
        self.opener = urllib.request.build_opener(NoRedirect)

    def request(self, method, path, body=None, ndjson=False, missing_ok=False):
        data = (body if ndjson else json.dumps(body, ensure_ascii=False)) if body is not None else None
        headers = {"Content-Type": "application/x-ndjson" if ndjson else "application/json"}
        if self.api_key:
            headers["Authorization"] = "ApiKey " + self.api_key
        request = urllib.request.Request(
            self.url + path, data=data.encode("utf-8") if data is not None else None,
            headers=headers, method=method)
        try:
            with self.opener.open(request, timeout=60) as response:
                result = response.read()
                value = json.loads(result) if result else {}
                if value.get("timed_out") or value.get("_shards", {}).get("failed", 0):
                    raise MigrationError("Elasticsearch returned an incomplete result")
                return value
        except urllib.error.HTTPError as error:
            if missing_ok and error.code == 404:
                return None
            raise MigrationError(f"Elasticsearch request failed (HTTP {error.code})") from None
        except (urllib.error.URLError, TimeoutError):
            raise MigrationError("Cannot contact Elasticsearch") from None


def checkpoint(elastic, index):
    shards = elastic.request("GET", f"/{index}/_stats?level=shards")["indices"][index]["shards"]
    return {key: next(shard["seq_no"]["max_seq_no"] for shard in copies
                      if shard["routing"]["primary"]) for key, copies in shards.items()}


def migrate(elastic, source, target, execute=False, writers_stopped=False):
    for index in (source, target):
        if not re.fullmatch(r"[a-z0-9][a-z0-9_-]*", index):
            raise MigrationError("Invalid index name")
    if source == target:
        raise MigrationError("Source and target must be different indices")
    metadata = elastic.request("GET", f"/{source}")
    if set(metadata) != {source}:
        raise MigrationError("Source must be a concrete index, not an alias")
    if not {"title", "description", "addresses"}.issubset(metadata[source]["mappings"]["properties"]):
        raise MigrationError("Source does not have the Jobs projection mapping")
    if elastic.request("HEAD", f"/{target}", missing_ok=True) is not None:
        raise MigrationError("Target already exists; use a new index name")
    if not execute:
        return elastic.request("GET", f"/{source}/_count")["count"]
    if not writers_stopped:
        raise MigrationError("Stop all Jobs projection writers, then pass --writers-stopped")

    before = checkpoint(elastic, source)
    # Include acknowledged CDC writes that have not reached ES's periodic refresh yet.
    elastic.request("POST", f"/{source}/_refresh")
    count = elastic.request("GET", f"/{source}/_count")["count"]
    info = metadata[source]
    mappings = info["mappings"]
    for field in ("searchTitle", "searchDescription", "searchSkills"):
        mappings["properties"][field] = {"type": "text", "analyzer": "standard"}
    mappings["properties"]["searchSkills"]["fields"] = {"raw": {"type": "keyword"}}
    settings = info["settings"]["index"]
    elastic.request("PUT", f"/{target}", {
        "settings": {key: settings[key] for key in ("number_of_shards", "number_of_replicas")},
        "mappings": mappings,
    })
    scroll = None
    copied = 0
    try:
        result = elastic.request("POST", f"/{source}/_search?scroll=2m&allow_partial_search_results=false", {
            "size": 250, "sort": ["_doc"], "version": True, "query": {"match_all": {}},
        })
        while True:
            scroll = result["_scroll_id"]
            hits = result["hits"]["hits"]
            if not hits:
                break
            lines = []
            for hit in hits:
                doc = enrich(hit["_source"])
                version = doc.get("cdcLsn", 0)
                if type(version) is not int or version <= 0 or version != hit["_version"]:
                    raise MigrationError("Source document has an invalid external WAL version")
                lines.append(json.dumps({"index": {
                    "_index": target, "_id": hit["_id"],
                    "version": version, "version_type": "external",
                }}))
                lines.append(json.dumps(doc, ensure_ascii=False))
            bulk = elastic.request("POST", "/_bulk", "\n".join(lines) + "\n", ndjson=True)
            if bulk["errors"]:
                raise MigrationError("Bulk copy failed; target is incomplete. Keep using the source index")
            copied += len(hits)
            result = elastic.request("POST", "/_search/scroll", {"scroll": "2m", "scroll_id": scroll})
        elastic.request("POST", f"/{target}/_refresh")
        if (checkpoint(elastic, source) != before or copied != count
                or elastic.request("GET", f"/{target}/_count")["count"] != count):
            raise MigrationError("Source changed or counts differ; do not switch to this target")
        return copied
    finally:
        if scroll:
            elastic.request("DELETE", "/_search/scroll", {"scroll_id": [scroll]})


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source", required=True)
    parser.add_argument("--target", required=True)
    parser.add_argument("--execute", action="store_true", help="Create and populate the new index")
    parser.add_argument("--writers-stopped", action="store_true", help="All Jobs projection writers have been stopped")
    args = parser.parse_args()
    try:
        elastic = Elastic(os.environ.get("JOBS_ELASTICSEARCH_URL", "http://localhost:9200"),
                          os.environ.get("JOBS_ELASTICSEARCH_API_KEY", ""))
        count = migrate(elastic, args.source, args.target, args.execute, args.writers_stopped)
        print(f"{'Copied' if args.execute else 'Dry run:'} {count} documents (including tombstones).")
        if args.execute:
            print("Verified. Set JOBS_ELASTICSEARCH_INDEX to the target before restarting Jobs.")
    except MigrationError as error:
        print(str(error))
        print("Keep the source index and configuration; inspect the target before retrying.")
        raise SystemExit(1) from None
    except (KeyError, ValueError, TypeError):
        # Do not include Elasticsearch bodies, documents, URLs or credentials in output.
        print("Migration did not complete. Keep the source index and configuration; inspect the target before retrying.")
        raise SystemExit(1) from None


if __name__ == "__main__":
    main()
