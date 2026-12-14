import copy
import importlib.util
import json
from pathlib import Path
import unittest


spec = importlib.util.spec_from_file_location("migration", Path(__file__).with_name("migrate-search-index.py"))
migration = importlib.util.module_from_spec(spec)
spec.loader.exec_module(migration)


class FakeElastic:
    def __init__(self):
        self.calls = []
        self.changed = False
        self.bulk_error = False
        self.checkpoints = 0
        self.hits = [
            {"_id": "job", "_version": 9007199254740993, "_source": {
                "title": "LẬP TRÌNH VIÊN Đà Nẵng", "description": "Kỹ sư dữ liệu",
                "model": {"skills": ["C++", "JavaScript"]},
                "cdcLsn": 9007199254740993, "deleted": False,
            }},
            {"_id": "deleted-job", "_version": 9007199254740994, "_source": {
                "id": "deleted-job", "deleted": True, "cdcLsn": 9007199254740994,
            }},
        ]

    def request(self, method, path, body=None, **kwargs):
        self.calls.append((method, path, copy.deepcopy(body)))
        if method == "HEAD":
            return None
        if path == "/source" and method == "GET":
            return {"source": {
                "mappings": {"dynamic": "strict", "properties": {
                    "title": {"type": "wildcard"}, "description": {"type": "wildcard"},
                    "addresses": {"type": "nested"},
                }},
                "settings": {"index": {"number_of_shards": "1", "number_of_replicas": "0"}},
            }}
        if path.endswith("/_count"):
            return {"count": 2}
        if "_stats" in path:
            self.checkpoints += 1
            return {"indices": {"source": {"shards": {"0": [{
                "routing": {"primary": True},
                "seq_no": {"max_seq_no": 2 if self.changed and self.checkpoints > 1 else 1},
            }]}}}}
        if path.startswith("/source/_search?"):
            return {"_scroll_id": "test-scroll", "hits": {"hits": copy.deepcopy(self.hits)}}
        if path == "/_search/scroll" and method == "POST":
            return {"_scroll_id": "test-scroll", "hits": {"hits": []}}
        if path == "/_bulk":
            return {"errors": self.bulk_error}
        return {}


class MigrationTests(unittest.TestCase):
    def test_legacy_hot_fields_default_to_stored_policy_without_changing_content(self):
        document = {"title": "Java", "model": {
            "skills": [], "data": {"title": "Java"}, "publicData": {"isHot": None}, "summary": {},
        }}
        result = migration.enrich(document)
        self.assertFalse(result["isHot"])
        for field in ("data", "publicData", "summary"):
            self.assertFalse(result["model"][field]["isHot"])
            self.assertIsNone(result["model"][field]["hotUntil"])
        self.assertEqual("Java", result["model"]["data"]["title"])

    def test_existing_hot_values_and_tombstones_are_preserved(self):
        document = {"title": "Java", "isHot": True, "hotUntil": "2027-01-01T00:00:00Z",
                    "model": {"skills": [], "data": {}, "summary": {"isHot": False}}}
        result = migration.enrich(document)
        self.assertTrue(result["model"]["data"]["isHot"])
        self.assertEqual(document["hotUntil"], result["model"]["data"]["hotUntil"])
        self.assertFalse(result["model"]["summary"]["isHot"])
        tombstone = {"id": "deleted-job", "deleted": True, "cdcLsn": 123}
        self.assertEqual(tombstone, migration.enrich(dict(tombstone)))

    def test_dry_run_never_writes(self):
        elastic = FakeElastic()
        self.assertEqual(2, migration.migrate(elastic, "source", "target"))
        self.assertTrue(all(method in ("GET", "HEAD") for method, _, _ in elastic.calls))

    def test_requires_stopped_writers_before_creating_target(self):
        elastic = FakeElastic()
        with self.assertRaises(migration.MigrationError):
            migration.migrate(elastic, "source", "target", execute=True)
        self.assertFalse(any(method == "PUT" for method, _, _ in elastic.calls))

    def test_copies_folded_fields_tombstones_and_exact_external_versions(self):
        elastic = FakeElastic()
        self.assertEqual(2, migration.migrate(elastic, "source", "target", True, True))
        bulk = next(body for _, path, body in elastic.calls if path == "/_bulk")
        metadata, document, deleted_metadata, tombstone = [json.loads(line) for line in bulk.splitlines()]
        self.assertEqual(9007199254740993, metadata["index"]["version"])
        self.assertEqual("external", metadata["index"]["version_type"])
        self.assertEqual("lap trinh vien da nang", document["searchTitle"])
        self.assertEqual("ky su du lieu", document["searchDescription"])
        self.assertEqual(["c++", "javascript"], document["searchSkills"])
        paths = [path for _, path, _ in elastic.calls]
        self.assertLess(paths.index("/source/_refresh"), paths.index("/source/_count"))
        self.assertEqual(9007199254740994, deleted_metadata["index"]["version"])
        self.assertEqual(elastic.hits[1]["_source"], tombstone)
        self.assertIn(("DELETE", "/_search/scroll", {"scroll_id": ["test-scroll"]}), elastic.calls)
        self.assertFalse(any(method in ("PUT", "DELETE") and path == "/source"
                             for method, path, _ in elastic.calls))

    def test_rejects_source_changes_during_copy(self):
        elastic = FakeElastic()
        elastic.changed = True
        with self.assertRaisesRegex(migration.MigrationError, "Source changed"):
            migration.migrate(elastic, "source", "target", True, True)

    def test_rejects_invalid_versions_and_clears_scroll(self):
        elastic = FakeElastic()
        elastic.hits[0]["_version"] += 1
        with self.assertRaisesRegex(migration.MigrationError, "WAL version"):
            migration.migrate(elastic, "source", "target", True, True)
        self.assertFalse(any(path == "/_bulk" for _, path, _ in elastic.calls))
        self.assertEqual("DELETE", elastic.calls[-1][0])

    def test_rejects_bulk_failures(self):
        elastic = FakeElastic()
        elastic.bulk_error = True
        with self.assertRaisesRegex(migration.MigrationError, "Bulk copy failed"):
            migration.migrate(elastic, "source", "target", True, True)

    def test_rejects_same_index_and_embedded_credentials(self):
        with self.assertRaises(migration.MigrationError):
            migration.migrate(FakeElastic(), "source", "source", True, True)
        with self.assertRaises(migration.MigrationError):
            migration.Elastic("https://user:password@example.test", "")


if __name__ == "__main__":
    unittest.main()
