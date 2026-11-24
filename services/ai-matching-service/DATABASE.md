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
The matching database stores candidate preview results and retains the
`APPLICATION` and ranking tables for future recruiter matching work.
