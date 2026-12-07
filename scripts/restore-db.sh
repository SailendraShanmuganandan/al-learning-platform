#!/usr/bin/env bash
set -euo pipefail

if [ "$#" -ne 1 ]; then
  echo "Usage: $0 <path-to-backup.dump>"
  echo "Example: $0 backups/backup_20261120_120000.dump"
  exit 1
fi

DUMP_FILE="$1"

if [ ! -f "${DUMP_FILE}" ]; then
  echo "ERROR: Backup file does not exist: ${DUMP_FILE}" >&2
  exit 1
fi

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_ROOT="$(cd "${SCRIPT_DIR}/.." && pwd)"

# Load .env variables if present
if [ -f "${PROJECT_ROOT}/.env" ]; then
  set -a
  # shellcheck disable=SC1091
  source "${PROJECT_ROOT}/.env"
  set +a
fi

DB_NAME="${POSTGRES_DB:-al_learning}"
DB_USER="${POSTGRES_USER:-al_admin}"

if docker compose version >/dev/null 2>&1; then
  DOCKER_COMPOSE_CMD="docker compose"
else
  DOCKER_COMPOSE_CMD="docker-compose"
fi

echo "=== WARNING: You are about to restore database '${DB_NAME}' from: ${DUMP_FILE} ==="
echo "Existing data will be overwritten/cleaned!"
read -r -p "Are you sure you want to proceed? [y/N] " CONFIRM
if [[ ! "${CONFIRM}" =~ ^[Yy]$ ]]; then
  echo "Restore cancelled."
  exit 0
fi

echo "=== Restoring database '${DB_NAME}' ==="

${DOCKER_COMPOSE_CMD} -f "${PROJECT_ROOT}/docker-compose.staging.yml" exec -T postgres \
  pg_restore -U "${DB_USER}" -d "${DB_NAME}" --clean --if-exists < "${DUMP_FILE}" || {
    # Note: pg_restore returns non-zero if warnings occurred during clean (e.g. non-existent tables dropped)
    echo "pg_restore finished with status $? (warnings during drop table on a fresh DB are normal)."
  }

echo "=== Restore completed for '${DB_NAME}' ==="
