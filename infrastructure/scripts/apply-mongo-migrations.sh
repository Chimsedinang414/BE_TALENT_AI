#!/bin/sh
set -eu
for migration in /migrations/V*.js; do
    mongosh --quiet \
        --username "$MONGO_INITDB_ROOT_USERNAME" \
        --password "$MONGO_INITDB_ROOT_PASSWORD" \
        --authenticationDatabase admin \
        --file "$migration"
done
