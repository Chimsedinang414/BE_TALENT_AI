# Matching database

The service uses its own PostgreSQL database `searchjob_matching` and schema `matching`.
The schema is defined in `../../infrastructure/scripts/db-init/02_init_matching.sql`.

Set `MATCHING_DB_PASSWORD` in the root `.env`. For a new PostgreSQL volume,
`docker compose -f docker-compose.infra.yml up -d postgres` runs the initialization script automatically.

For an existing local PostgreSQL volume, initialization scripts are not rerun automatically.
After recreating the PostgreSQL container with the updated Compose environment, apply the script once:

```powershell
docker compose -f docker-compose.infra.yml up -d --no-deps postgres
docker exec searchjob-postgres psql -U postgres -d postgres -v ON_ERROR_STOP=1 -f /docker-entrypoint-initdb.d/02_init_matching.sql
```

The script is safe to rerun. It does not delete existing databases or tables.
The matching database stores candidate previews and application match results.
`matching.processed_events` has a unique event ID and is committed in the same
transaction as a scored result. Apply the updated
SQL script to existing volumes before enabling the Kafka consumer.

The service consumes `application.created` from `searchjob.application.events`.
Transient failures move through `searchjob.matching.retry.1m`, `.5m`, and `.15m`;
invalid input or exhausted retries move to `searchjob.matching.dlq` with the event
ID and reason. Replay a corrected DLQ message by
publishing its `original_event` back to the application topic with the original
event ID. The `/metrics` endpoint reports consumer lag, AI failures, breaker
state, and retained DLQ messages. `MATCHING_KAFKA_ENABLED=false` disables Kafka
for isolated preview development.
