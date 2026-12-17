"""Idempotently register or sync Debezium connectors; passwords are resolved inside Kafka Connect."""
import argparse
import json
import re
import time
import urllib.error
import urllib.request
from pathlib import Path

PRESERVED_KEYS = ("topic.prefix", "slot.name", "publication.name")


def fetch_json(url: str, timeout: int = 10):
    try:
        with urllib.request.urlopen(url, timeout=timeout) as response:
            return response.status, json.load(response)
    except urllib.error.HTTPError as err:
        if err.code == 404:
            return 404, None
        raise


def is_connector_running(status: dict) -> bool:
    if not status:
        return False
    states = [task.get("state") for task in status.get("tasks", [])]
    return status.get("connector", {}).get("state") == "RUNNING" and bool(states) and all(
        s == "RUNNING" for s in states
    )


def normalize_config(config: dict) -> dict:
    # Kafka Connect injects "name" into GET /connectors/<name>/config responses.
    return {k: str(v) for k, v in config.items() if k != "name"}


def main(argv=None):
    parser = argparse.ArgumentParser()
    parser.add_argument("--connect-url", default="http://localhost:18083")
    parser.add_argument("--service", choices=("application", "company", "jobs"), default="application")
    parser.add_argument("--name")
    parser.add_argument("--timeout", type=int, default=120)
    parser.add_argument("--topic-prefix")
    parser.add_argument("--slot-name")
    parser.add_argument("--publication-name")
    parser.add_argument(
        "--preserve-existing",
        action="store_true",
        help="Keep existing slot.name, topic.prefix, and publication.name when updating a connector; skip PUT if unchanged and RUNNING.",
    )
    parser.add_argument(
        "--only-if-exists",
        action="store_true",
        help="Exit without creating the connector when it is not yet registered in Kafka Connect.",
    )
    args = parser.parse_args(argv)

    name = args.name or args.service + "-postgres-cdc"
    if not re.fullmatch(r"[A-Za-z0-9._-]+", name):
        parser.error("Connector name must contain letters, numbers, '.', '_' or '-'")

    base = args.connect_url.rstrip("/") + "/connectors/" + name
    existing_status_code, existing_config = (None, None)
    if args.preserve_existing or args.only_if_exists:
        existing_status_code, existing_config = fetch_json(base + "/config", timeout=10)
        if existing_status_code == 404 and args.only_if_exists:
            print(f"{name}: connector not registered; skipping (--only-if-exists)")
            return

    def resolve_setting(cli_value, key, default_value):
        if cli_value:
            return cli_value
        if args.preserve_existing and existing_config and existing_config.get(key):
            return existing_config[key]
        return default_value

    topic_prefix = resolve_setting(args.topic_prefix, "topic.prefix", args.service + "-cdc")
    slot_name = resolve_setting(args.slot_name, "slot.name", args.service + "_cqrs")
    publication_name = resolve_setting(args.publication_name, "publication.name", args.service + "_cqrs")

    if not re.fullmatch(r"[A-Za-z0-9._-]+", topic_prefix):
        parser.error("Topic prefix must contain letters, numbers, '.', '_' or '-'")
    if not re.fullmatch(r"[a-z0-9_]{1,63}", slot_name) or not re.fullmatch(r"[a-z0-9_]{1,63}", publication_name):
        parser.error("Slot/publication names must contain 1-63 lowercase letters, numbers or '_'")

    config = json.loads(Path(__file__).with_name(args.service + "-connector.json").read_text(encoding="utf-8"))
    config.update({"topic.prefix": topic_prefix, "slot.name": slot_name, "publication.name": publication_name})

    if args.preserve_existing and existing_config is not None:
        if normalize_config(existing_config) == normalize_config(config):
            status_code, status_body = fetch_json(base + "/status", timeout=10)
            if status_code == 200 and is_connector_running(status_body):
                print(f"{name}: config unchanged (slot={slot_name}) and RUNNING")
                return

    request = urllib.request.Request(
        base + "/config",
        data=json.dumps(config).encode("utf-8"),
        headers={"Content-Type": "application/json"},
        method="PUT",
    )
    with urllib.request.urlopen(request, timeout=30) as response:
        assert response.status in (200, 201)

    deadline = time.monotonic() + args.timeout
    while time.monotonic() < deadline:
        with urllib.request.urlopen(base + "/status", timeout=10) as response:
            status = json.load(response)
        states = [task["state"] for task in status.get("tasks", [])]
        if is_connector_running(status):
            print(f"{name}: connector and tasks RUNNING (slot={slot_name})")
            return
        if "FAILED" in states or status["connector"]["state"] == "FAILED":
            raise SystemExit(
                f"{name}: connector FAILED (slot={slot_name}). Inspect Kafka Connect logs and database replication/publication permissions."
            )
        time.sleep(2)
    raise SystemExit(f"{name}: timed out waiting for connector tasks")


if __name__ == "__main__":
    main()
