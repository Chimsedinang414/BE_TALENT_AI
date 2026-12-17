"""Unit tests for register-application-cdc.py."""
import importlib.util
import json
import threading
import unittest
from http.server import BaseHTTPRequestHandler, HTTPServer
from pathlib import Path

MODULE_PATH = Path(__file__).with_name("register-application-cdc.py")
SPEC = importlib.util.spec_from_file_location("register_application_cdc", MODULE_PATH)
MOD = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(MOD)


class FakeConnectServer:
    def __init__(self, connectors=None):
        self.connectors = dict(connectors or {})
        self.put_calls = []
        parent = self

        class Handler(BaseHTTPRequestHandler):
            def log_message(self, fmt, *args):
                return

            def _send(self, code, payload=None):
                self.send_response(code)
                self.send_header("Content-Type", "application/json")
                self.end_headers()
                if payload is not None:
                    self.wfile.write(json.dumps(payload).encode("utf-8"))

            def do_GET(self):
                parts = self.path.strip("/").split("/")
                if len(parts) == 3 and parts[0] == "connectors":
                    name, action = parts[1], parts[2]
                    entry = parent.connectors.get(name)
                    if entry is None:
                        return self._send(404, {"error_code": 404})
                    if action == "config":
                        return self._send(200, dict(entry["config"], name=name))
                    if action == "status":
                        return self._send(200, entry["status"])
                return self._send(404)

            def do_PUT(self):
                parts = self.path.strip("/").split("/")
                length = int(self.headers.get("Content-Length", "0"))
                body = json.loads(self.rfile.read(length).decode("utf-8"))
                name = parts[1]
                parent.put_calls.append((name, body))
                parent.connectors[name] = {
                    "config": body,
                    "status": {
                        "name": name,
                        "connector": {"state": "RUNNING"},
                        "tasks": [{"id": 0, "state": "RUNNING"}],
                    },
                }
                return self._send(200, body)

        self.server = HTTPServer(("127.0.0.1", 0), Handler)
        self.thread = threading.Thread(target=self.server.serve_forever, daemon=True)

    @property
    def url(self):
        host, port = self.server.server_address
        return f"http://{host}:{port}"

    def __enter__(self):
        self.thread.start()
        return self

    def __exit__(self, exc_type, exc, tb):
        self.server.shutdown()
        self.server.server_close()


class RegisterApplicationCdcTests(unittest.TestCase):
    def _load_template(self, service):
        return json.loads(Path(__file__).with_name(f"{service}-connector.json").read_text(encoding="utf-8"))

    def test_should_skip_put_when_preserve_existing_and_config_unchanged_and_running(self):
        cfg = self._load_template("application")
        cfg["slot.name"] = "application_cqrs_neon"
        running = {"name": "application-postgres-cdc", "connector": {"state": "RUNNING"}, "tasks": [{"id": 0, "state": "RUNNING"}]}

        with FakeConnectServer({"application-postgres-cdc": {"config": cfg, "status": running}}) as srv:
            MOD.main(["--connect-url", srv.url, "--service", "application", "--preserve-existing", "--only-if-exists"])
            self.assertEqual(srv.put_calls, [])

    def test_should_preserve_neon_slot_and_update_tables_when_config_changed(self):
        old_cfg = self._load_template("jobs")
        old_cfg["slot.name"] = "jobs_cqrs_neon"
        old_cfg["table.include.list"] = "jobs.job_posts,jobs.company_visibility"
        running = {"name": "jobs-postgres-cdc", "connector": {"state": "RUNNING"}, "tasks": [{"id": 0, "state": "RUNNING"}]}

        with FakeConnectServer({"jobs-postgres-cdc": {"config": old_cfg, "status": running}}) as srv:
            MOD.main(["--connect-url", srv.url, "--service", "jobs", "--preserve-existing", "--only-if-exists"])
            self.assertEqual(len(srv.put_calls), 1)
            name, pushed = srv.put_calls[0]
            self.assertEqual(name, "jobs-postgres-cdc")
            self.assertEqual(pushed["slot.name"], "jobs_cqrs_neon")
            self.assertIn("jobs.user_visibility", pushed["table.include.list"])

    def test_should_skip_missing_connector_when_only_if_exists_set(self):
        with FakeConnectServer({}) as srv:
            MOD.main(["--connect-url", srv.url, "--service", "company", "--preserve-existing", "--only-if-exists"])
            self.assertEqual(srv.put_calls, [])

    def test_should_allow_explicit_slot_override_with_preserve_existing(self):
        cfg = self._load_template("company")
        cfg["slot.name"] = "company_cqrs_neon"
        running = {"name": "company-postgres-cdc", "connector": {"state": "RUNNING"}, "tasks": [{"id": 0, "state": "RUNNING"}]}

        with FakeConnectServer({"company-postgres-cdc": {"config": cfg, "status": running}}) as srv:
            MOD.main(["--connect-url", srv.url, "--service", "company", "--preserve-existing", "--slot-name", "company_cqrs_v2"])
            self.assertEqual(len(srv.put_calls), 1)
            self.assertEqual(srv.put_calls[0][1]["slot.name"], "company_cqrs_v2")


if __name__ == "__main__":
    unittest.main()
