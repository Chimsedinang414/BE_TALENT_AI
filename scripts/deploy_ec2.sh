#!/usr/bin/env bash
set -euo pipefail

DEPLOY_INFRA="${DEPLOY_INFRA:-false}"

git fetch origin main
git checkout main
git pull --ff-only origin main

docker compose pull

if [[ "$DEPLOY_INFRA" == "true" ]]; then
  docker compose -f docker-compose.infra.yml -f docker-compose.yml up -d --build
else
  docker compose up -d --build
fi

docker image prune -f
docker compose ps
