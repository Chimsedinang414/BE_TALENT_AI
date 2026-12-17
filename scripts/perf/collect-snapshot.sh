#!/usr/bin/env bash
# =============================================================================
# TalentAI Backend — Phase 0 Performance Snapshot Collector
# Captures host RAM/swap/disk, Docker container RSS, Postgres connections,
# Redis command stats, Elasticsearch search stats, and TCP socket summary.
#
# Usage:
#   bash scripts/perf/collect-snapshot.sh [label]
#   Example: bash scripts/perf/collect-snapshot.sh idle
#            bash scripts/perf/collect-snapshot.sh peak
# =============================================================================
set -euo pipefail

LABEL="${1:-snapshot}"
TIMESTAMP="$(date +%Y%m%d-%H%M%S)"
OUT_DIR="${PERF_SNAPSHOT_DIR:-./perf-snapshots}"
OUT_FILE="${OUT_DIR}/${TIMESTAMP}-${LABEL}.txt"

POSTGRES_CONTAINER="${POSTGRES_CONTAINER:-searchjob-postgres}"
REDIS_CONTAINER="${REDIS_CONTAINER:-searchjob-redis}"
ES_URL="${ES_URL:-http://127.0.0.1:9200}"

mkdir -p "${OUT_DIR}"

{
  echo "============================================================"
  echo "TalentAI Performance Snapshot — label=${LABEL} time=$(date -Iseconds)"
  echo "Git commit: $(git rev-parse --short HEAD 2>/dev/null || echo 'unknown')"
  echo "============================================================"
  echo

  echo "--- 1. HOST MEMORY & SWAP (free -h / swapon) ---"
  free -h 2>/dev/null || echo "(free command unavailable)"
  swapon --show 2>/dev/null || echo "(swapon unavailable or no swap)"
  echo

  echo "--- 2. DISK USAGE (df -h) ---"
  df -h / 2>/dev/null || df -h
  echo

  echo "--- 3. TCP SOCKET SUMMARY (ss -s) ---"
  ss -s 2>/dev/null || netstat -an 2>/dev/null | head -n 20 || echo "(ss unavailable)"
  echo

  echo "--- 4. DOCKER CONTAINER STATS (docker stats --no-stream) ---"
  docker stats --no-stream --format "table {{.Name}}\t{{.CPUPerc}}\t{{.MemUsage}}\t{{.MemPerc}}\t{{.NetIO}}\t{{.PIDs}}" 2>/dev/null \
    || echo "(docker stats unavailable)"
  echo

  echo "--- 5. POSTGRES CONNECTIONS (pg_stat_activity) ---"
  if docker ps --format '{{.Names}}' 2>/dev/null | grep -qx "${POSTGRES_CONTAINER}"; then
    docker exec "${POSTGRES_CONTAINER}" psql -U postgres -c \
      "SELECT count(*) AS total_connections FROM pg_stat_activity;" 2>/dev/null || true
    docker exec "${POSTGRES_CONTAINER}" psql -U postgres -c \
      "SELECT datname, usename, state, count(*) FROM pg_stat_activity GROUP BY datname, usename, state ORDER BY count(*) DESC;" 2>/dev/null || true
  else
    echo "(container ${POSTGRES_CONTAINER} not running locally)"
  fi
  echo

  echo "--- 6. REDIS MEMORY & COMMANDSTATS ---"
  if docker ps --format '{{.Names}}' 2>/dev/null | grep -qx "${REDIS_CONTAINER}"; then
    if [ -n "${REDIS_PASSWORD:-}" ]; then
      docker exec -e REDISCLI_AUTH="${REDIS_PASSWORD}" "${REDIS_CONTAINER}" redis-cli INFO memory 2>/dev/null | grep -E "used_memory_human|maxmemory_human|evicted_keys" || true
      docker exec -e REDISCLI_AUTH="${REDIS_PASSWORD}" "${REDIS_CONTAINER}" redis-cli INFO commandstats 2>/dev/null || true
    else
      echo "(Set REDIS_PASSWORD in env to inspect Redis stats)"
    fi
  else
    echo "(container ${REDIS_CONTAINER} not running locally)"
  fi
  echo

  echo "--- 7. ELASTICSEARCH SEARCH STATS ---"
  curl -fsS "${ES_URL}/_nodes/stats/indices/search?pretty" 2>/dev/null | head -n 40 \
    || echo "(Elasticsearch unreachable at ${ES_URL})"
  echo
} | tee "${OUT_FILE}"

echo "Saved snapshot to: ${OUT_FILE}"
