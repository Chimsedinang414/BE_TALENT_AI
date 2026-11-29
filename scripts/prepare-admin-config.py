"""Regenerate the standalone admin Compose file from the existing service definitions.

Run only when the source Compose files change. Requires PyYAML.
No credentials are read or written by this generator.
"""
from pathlib import Path

import yaml

ROOT = Path(__file__).resolve().parents[1]
infra = yaml.safe_load((ROOT / "docker-compose.infra.yml").read_text(encoding="utf-8"))
apps = yaml.safe_load((ROOT / "docker-compose.yml").read_text(encoding="utf-8"))
services = {}
for name in ("redis", "kafka"):
    service = infra["services"][name]
    service.pop("container_name", None)
    service.pop("ports", None)  # Only the gateway is published on the host.
    if name == "kafka":
        # The CLI health probe otherwise inherits the broker's heap and competes
        # with it inside the same 512 MB container.
        service["healthcheck"] = {
            "test": ["CMD-SHELL", "KAFKA_HEAP_OPTS='-Xms16m -Xmx64m' /opt/kafka/bin/kafka-topics.sh --bootstrap-server localhost:9092 --list || exit 1"],
            "interval": "30s", "timeout": "30s", "start_period": "60s", "retries": 5,
        }
    services[name] = service

for name in ("auth-service", "company-service", "job-posting-service", "payment-service", "api-gateway"):
    service = apps["services"][name]
    service.pop("container_name", None)
    service.pop("ports", None)
    env = dict(item.split("=", 1) for item in service["environment"])
    for key in list(env):
        if key.startswith(("APP_MATCHING_", "MATCHING_SERVICE_")) or key == "MANAGEMENT_ZIPKIN_TRACING_ENDPOINT":
            del env[key]
    env["MANAGEMENT_TRACING_ENABLED"] = "false"
    if name != "api-gateway":
        service["build"] = {
            "context": "./services/" + name,
            "dockerfile": "../../infrastructure/docker/Dockerfile.admin",
        }
        # Bound database connections when four services share a development DB.
        env["SPRING_DATASOURCE_HIKARI_MAXIMUM_POOL_SIZE"] = "5"
        env["SPRING_DATASOURCE_HIKARI_MINIMUM_IDLE"] = "1"
        service["depends_on"] = {"redis": {"condition": "service_healthy"}}
        if name != "auth-service":
            service["depends_on"]["kafka"] = {"condition": "service_healthy"}
        for key in ("SPRING_DATASOURCE_URL", "SPRING_DATASOURCE_USERNAME", "SPRING_DATASOURCE_PASSWORD"):
            variable = env[key].removeprefix("${").removesuffix("}")
            env[key] = "${" + variable + ":?Set " + variable + " in .env}"
    if name == "auth-service":
        env["SPRING_PROFILES_ACTIVE"] = "docker,local-admin"
        service["env_file"] = [".env.admin.local"]
        # SMTP is optional for password login; Redis/DB still participate in readiness.
        env["MANAGEMENT_HEALTH_MAIL_ENABLED"] = "false"
    if name == "job-posting-service":
        env["JOBS_GRPC_ENABLED"] = "false"  # REST admin does not use internal matching gRPC.
        env.pop("JOBS_GRPC_SERVICE_TOKEN", None)
        env.pop("SPRING_FLYWAY_URL", None)  # Use JOBS_DB_URL, never a hardcoded cloud host.
        # No Elasticsearch dependency exists in the current Job Posting source or pom.
        env.pop("SPRING_ELASTICSEARCH_URIS", None)
        env.pop("ELASTICSEARCH_INDEX_JOBS", None)
        # Listing jobs in an admin dashboard must not start background job mutations.
        env["JOBS_SCHEDULING_ENABLED"] = "false"
    if name == "api-gateway":
        service["ports"] = ["127.0.0.1:${GATEWAY_PORT:-8000}:3000"]
        env["FRONTEND_URL"] = "${FRONTEND_URL:-http://localhost:3000}"
        service["depends_on"]["redis"] = {"condition": "service_healthy"}
    # These are real configured secrets, not defaults or generated placeholders.
    for key in ("JWT_SECRET", "REDIS_PASSWORD"):
        if key in env:
            env[key] = "${" + key + ":?Set " + key + " in .env}"
    service["environment"] = env
    services[name] = service

document = {
    "name": "talentai-admin",
    "services": services,
    "networks": {"searchjob-network": {"driver": "bridge"}},
    "volumes": {"redis_data": {}, "kafka_data": {}},
}
header = (
    "# Standalone local admin stack. Uses existing DB URLs from .env.\n"
    "# Do NOT merge with docker-compose.yml or docker-compose.infra.yml.\n"
    "# Start: powershell -File scripts/start-admin.ps1\n"
    "# Regenerate: python scripts/prepare-admin-config.py (requires PyYAML).\n\n"
)
(ROOT / "docker-compose.admin.yml").write_text(header + yaml.safe_dump(document, sort_keys=False, allow_unicode=True), encoding="utf-8")
print("Generated docker-compose.admin.yml; no secrets included.")
