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
  docker compose -f docker-compose.infra.yml -f docker-compose.yml up -d --remove-orphans
else
  docker compose up -d --remove-orphans
fi

docker image prune -f
docker compose ps
