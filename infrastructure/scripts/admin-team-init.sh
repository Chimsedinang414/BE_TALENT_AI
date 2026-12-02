#!/bin/sh
set -eu
# The upstream bootstrap expects this psql variable, while other passwords are
# read from process environment with \getenv. No password is logged here.
psql --username "$POSTGRES_USER" --dbname postgres -v ON_ERROR_STOP=1 \
  -v sub_db_password="$SUB_DB_PASSWORD" -f /opt/talentai/init-postgres.sql
