# TALENT_AI

## Local database setup

Each developer runs isolated database containers and volumes locally. Database schema changes are committed with their owning service so the team synchronizes by pulling code and applying migrations, not by sharing database dumps.

1. Copy `.env.example` to `.env` in the repository root, then fill every blank credential with a unique random local value. Compose intentionally refuses to start while required secrets are blank. `.env` is ignored by Git; never commit it or use local credentials in shared environments.
2. Start the infrastructure: `docker compose -f docker-compose.infra.yml up -d`.
3. Start auth-service; Flyway applies its versioned PostgreSQL migrations automatically. MongoDB creates the profile and notification databases, users, collections, validators, and indexes when its volume is first initialized.
4. For PostgreSQL changes, add the next `V<number>__description.sql` under `services/<service>/src/main/resources/db/migration/`; Flyway applies it when that service starts. For MongoDB changes, add the next zero-padded versioned script (for example `V002__add_profile_index.js`) under `infrastructure/scripts/db-init/`. Follow the ledger guard in `V001__initial_mongodb_schema.js` so each migration runs once, and apply pending scripts with:

   ```sh
   docker compose -f docker-compose.infra.yml exec -T mongodb sh -c 'for file in /migrations/*.js; do mongosh --quiet --username "$MONGO_INITDB_ROOT_USERNAME" --password "$MONGO_INITDB_ROOT_PASSWORD" --authenticationDatabase admin --file "$file" || exit 1; done'
   ```

   MongoDB initialization scripts run automatically for new volumes; the command above applies unapplied, ledger-tracked scripts to an existing local volume.

To inspect service health, run `docker compose -f docker-compose.infra.yml ps`. Database volumes are persistent and local to each developer. Removing them with `docker compose -f docker-compose.infra.yml down -v` permanently deletes local database data.