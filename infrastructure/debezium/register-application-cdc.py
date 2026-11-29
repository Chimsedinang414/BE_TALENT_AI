"""Idempotently register the connector; passwords are resolved inside Kafka Connect."""
import argparse
import json
import re
import time
import urllib.error
import urllib.request
from pathlib import Path


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--connect-url", default="http://localhost:18083")
    parser.add_argument("--service", choices=("application", "company", "jobs"), default="application")
    parser.add_argument("--name")
    parser.add_argument("--timeout", type=int, default=120)
    parser.add_argument("--topic-prefix")
    parser.add_argument("--slot-name")
    parser.add_argument("--publication-name")
    args = parser.parse_args()
    args.name = args.name or args.service + "-postgres-cdc"
    args.topic_prefix = args.topic_prefix or args.service + "-cdc"
    args.slot_name = args.slot_name or args.service + "_cqrs"
    args.publication_name = args.publication_name or args.service + "_cqrs"
    config = json.loads(Path(__file__).with_name(args.service + "-connector.json").read_text())
    if not re.fullmatch(r"[A-Za-z0-9._-]+", args.name) or not re.fullmatch(r"[A-Za-z0-9._-]+", args.topic_prefix):
        parser.error("Connector name and topic prefix must contain letters, numbers, '.', '_' or '-'")
    if not re.fullmatch(r"[a-z0-9_]{1,63}", args.slot_name) or not re.fullmatch(r"[a-z0-9_]{1,63}", args.publication_name):
        parser.error("Slot/publication names must contain 1-63 lowercase letters, numbers or '_'")
    config.update({"topic.prefix": args.topic_prefix, "slot.name": args.slot_name, "publication.name": args.publication_name})
    base = args.connect_url.rstrip("/") + "/connectors/" + args.name
    request = urllib.request.Request(base + "/config", data=json.dumps(config).encode(),
                                     headers={"Content-Type": "application/json"}, method="PUT")
    with urllib.request.urlopen(request, timeout=30) as response:
        assert response.status in (200, 201)
    deadline = time.monotonic() + args.timeout
    while time.monotonic() < deadline:
        with urllib.request.urlopen(base + "/status", timeout=10) as response:
            status = json.load(response)
        states = [task["state"] for task in status.get("tasks", [])]
        if status["connector"]["state"] == "RUNNING" and states and all(s == "RUNNING" for s in states):
            print(f"{args.name}: connector and tasks RUNNING")
            return
        if "FAILED" in states or status["connector"]["state"] == "FAILED":
            raise SystemExit("Connector failed. Inspect Kafka Connect logs and database replication/publication permissions.")
        time.sleep(2)
    raise SystemExit("Timed out waiting for connector tasks")


if __name__ == "__main__":
    main()
