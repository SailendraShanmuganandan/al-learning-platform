#!/usr/bin/env bash
set -euo pipefail

# Determine script and project directory
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_ROOT="$(cd "${SCRIPT_DIR}/.." && pwd)"
BACKUP_DIR="${PROJECT_ROOT}/backups"

mkdir -p "${BACKUP_DIR}"

# Load .env variables if present
if [ -f "${PROJECT_ROOT}/.env" ]; then
  # Export non-comment lines
  set -a
  # shellcheck disable=SC1091
  source "${PROJECT_ROOT}/.env"
  set +a
fi

DB_NAME="${POSTGRES_DB:-al_learning}"
DB_USER="${POSTGRES_USER:-al_admin}"
CONTAINER_NAME="al_postgres_staging"
TIMESTAMP="$(date +'%Y%m%d_%H%M%S')"
BACKUP_FILE="${BACKUP_DIR}/backup_${TIMESTAMP}.dump"

echo "=== Starting database backup for '${DB_NAME}' ==="

# Check docker compose command (supports both 'docker compose' and 'docker-compose')
if docker compose version >/dev/null 2>&1; then
  DOCKER_COMPOSE_CMD="docker compose"
else
  DOCKER_COMPOSE_CMD="docker-compose"
fi

# Run pg_dump in custom format inside the postgres container
${DOCKER_COMPOSE_CMD} -f "${PROJECT_ROOT}/docker-compose.staging.yml" exec -T postgres \
  pg_dump -U "${DB_USER}" -d "${DB_NAME}" -Fc > "${BACKUP_FILE}"

# Verify backup file size
if [ ! -s "${BACKUP_FILE}" ]; then
  echo "ERROR: Backup file is empty or was not created: ${BACKUP_FILE}" >&2
  rm -f "${BACKUP_FILE}"
  exit 1
fi

echo "SUCCESS: Backup created at: ${BACKUP_FILE}"
echo "Backup size: $(du -h "${BACKUP_FILE}" | cut -f1)"

# Retention: keep the last 14 dumps, remove older ones
echo "=== Enforcing retention: keeping latest 14 backups ==="
OLD_BACKUPS=$(ls -1t "${BACKUP_DIR}"/backup_*.dump 2>/dev/null | tail -n +15 || true)

if [ -n "${OLD_BACKUPS}" ]; then
  echo "Pruning older backups:"
  echo "${OLD_BACKUPS}"
  echo "${OLD_BACKUPS}" | xargs rm -f
else
  echo "No backups to prune (less than 15 total)."
fi

echo "=== Backup completed successfully ==="
