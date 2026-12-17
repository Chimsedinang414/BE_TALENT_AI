#!/usr/bin/env bash
set -euo pipefail

DEPLOY_INFRA="${DEPLOY_INFRA:-false}"

git fetch origin main
git checkout main
git pull --ff-only origin main

# Authenticate to GitHub Container Registry if credentials are provided
if [[ -n "${GHCR_TOKEN:-}" && -n "${GHCR_USER:-}" ]]; then
  echo "$GHCR_TOKEN" | docker login ghcr.io -u "$GHCR_USER" --password-stdin
fi

# Pull pre-built images from GHCR instead of compiling on EC2
docker compose pull --ignore-pull-failures

if [[ "$DEPLOY_INFRA" == "true" ]]; then
  if ! docker compose -f docker-compose.infra.yml up -d --wait --wait-timeout 300; then
    docker compose -f docker-compose.infra.yml ps
    docker compose -f docker-compose.infra.yml logs --tail=200 elasticsearch
    exit 1
  fi
  # Apply pending MongoDB migrations (idempotent; handles existing mongodb_data volumes)
  docker compose -f docker-compose.infra.yml exec -T mongodb sh /usr/local/bin/apply-mongo-migrations.sh
  if ! docker compose up -d --force-recreate --wait --wait-timeout 600 auth-service; then
    docker compose logs --tail=200 auth-service
    exit 1
  fi
  docker compose up -d
else
  # Infra services are intentionally outside this Compose config; preserve them as orphans.
  docker compose up -d
fi

docker image prune -f
docker compose ps
