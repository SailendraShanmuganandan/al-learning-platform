#!/usr/bin/env bash
set -euo pipefail

# =============================================================================
# Backup Verification Script
# Verifies the latest database dump and video_notes archive in backups/.
# Restores the dump into a temporary throwaway PostgreSQL container, runs a
# sanity query, cleans up, and prints PASS or FAIL with exit code 0 or 1.
# =============================================================================

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_ROOT="$(cd "${SCRIPT_DIR}/.." && pwd)"
BACKUP_DIR="${PROJECT_ROOT}/backups"

TEMP_CONTAINER="al_verify_backup_$$"

cleanup() {
  docker rm -f "${TEMP_CONTAINER}" >/dev/null 2>&1 || true
}
trap cleanup EXIT

fail() {
  echo "FAIL: $1" >&2
  exit 1
}

# 1. Locate and check readability of the latest database dump
LATEST_DUMP=$(ls -1t "${BACKUP_DIR}"/backup_*.dump 2>/dev/null | head -n 1 || true)
if [ -z "${LATEST_DUMP}" ]; then
  fail "No backup_*.dump files found in ${BACKUP_DIR}"
fi
if [ ! -r "${LATEST_DUMP}" ] || [ ! -s "${LATEST_DUMP}" ]; then
  fail "Latest dump is unreadable or empty: ${LATEST_DUMP}"
fi
echo "Checking latest DB dump: ${LATEST_DUMP}"

# 2. Check readability/integrity of latest video_notes archive if present
LATEST_FILES=$(ls -1t "${BACKUP_DIR}"/video_notes_*.tar.gz 2>/dev/null | head -n 1 || true)
if [ -z "${LATEST_FILES}" ]; then
  fail "No video_notes_*.tar.gz archives found in ${BACKUP_DIR}"
fi
if [ ! -r "${LATEST_FILES}" ] || [ ! -s "${LATEST_FILES}" ]; then
  fail "Latest files archive is unreadable or empty: ${LATEST_FILES}"
fi
if ! tar -tzf "${LATEST_FILES}" >/dev/null 2>&1; then
  fail "Latest files archive failed gzip/tar integrity check: ${LATEST_FILES}"
fi
echo "Checking latest files archive: ${LATEST_FILES} (OK)"

# 3. Start temporary throwaway PostgreSQL container
if ! docker run -d --rm \
  --name "${TEMP_CONTAINER}" \
  -e POSTGRES_USER=postgres \
  -e POSTGRES_PASSWORD=verify_temp_pw \
  -e POSTGRES_DB=verify_db \
  postgres:16-alpine >/dev/null; then
  fail "Could not start temporary postgres:16-alpine container"
fi

# Wait for PostgreSQL to accept connections
READY=0
for _ in $(seq 1 30); do
  if docker exec "${TEMP_CONTAINER}" pg_isready -U postgres -d verify_db >/dev/null 2>&1; then
    READY=1
    break
  fi
  sleep 1
done

if [ "${READY}" -ne 1 ]; then
  fail "Temporary PostgreSQL container did not become ready in time"
fi

# 4. Restore dump into throwaway database
if ! docker exec -i "${TEMP_CONTAINER}" \
  pg_restore -U postgres -d verify_db --no-owner --no-acl < "${LATEST_DUMP}" >/dev/null 2>&1; then
  # pg_restore may exit non-zero on harmless warnings; verify via sanity query below
  echo "INFO: pg_restore exited non-zero (checking restored schema via sanity query)..."
fi

# 5. Run sanity query
TABLE_COUNT=$(docker exec "${TEMP_CONTAINER}" \
  psql -U postgres -d verify_db -tAc "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = 'public';" 2>/dev/null | tr -d '[:space:]' || true)

if [ -z "${TABLE_COUNT}" ] || ! [[ "${TABLE_COUNT}" =~ ^[0-9]+$ ]] || [ "${TABLE_COUNT}" -lt 1 ]; then
  fail "Sanity query failed: expected >= 1 public tables after restore, got '${TABLE_COUNT}'"
fi

echo "PASS: Restored ${LATEST_DUMP} (${TABLE_COUNT} public tables) and verified ${LATEST_FILES}"
exit 0
