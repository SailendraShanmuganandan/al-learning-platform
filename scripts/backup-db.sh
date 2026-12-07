#!/usr/bin/env bash
set -euo pipefail

# Determine script and project directory
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_ROOT="$(cd "${SCRIPT_DIR}/.." && pwd)"
BACKUP_DIR="${PROJECT_ROOT}/backups"

mkdir -p "${BACKUP_DIR}"

# Load .env variables if present
if [ -f "${PROJECT_ROOT}/.env" ]; then
  set -a
  # shellcheck disable=SC1091
  source "${PROJECT_ROOT}/.env"
  set +a
fi

DB_NAME="${POSTGRES_DB:-al_learning}"
DB_USER="${POSTGRES_USER:-al_admin}"
COMPOSE_FILE="${PROJECT_ROOT}/docker-compose.staging.yml"
TIMESTAMP="$(date +'%Y%m%d_%H%M%S')"
BACKUP_FILE="${BACKUP_DIR}/backup_${TIMESTAMP}.dump"
FILES_ARCHIVE="${BACKUP_DIR}/video_notes_${TIMESTAMP}.tar.gz"

# Check docker compose command (supports both 'docker compose' and 'docker-compose')
if docker compose version >/dev/null 2>&1; then
  DOCKER_COMPOSE_CMD="docker compose"
else
  DOCKER_COMPOSE_CMD="docker-compose"
fi

echo "=== Starting database backup for '${DB_NAME}' ==="

# 1. Run pg_dump in custom format inside the postgres container
${DOCKER_COMPOSE_CMD} -f "${COMPOSE_FILE}" exec -T postgres \
  pg_dump -U "${DB_USER}" -d "${DB_NAME}" -Fc > "${BACKUP_FILE}"

if [ ! -s "${BACKUP_FILE}" ]; then
  echo "ERROR: Database backup file is empty or was not created: ${BACKUP_FILE}" >&2
  rm -f "${BACKUP_FILE}"
  exit 1
fi

echo "SUCCESS: Database backup created at: ${BACKUP_FILE}"
echo "Database backup size: $(du -h "${BACKUP_FILE}" | cut -f1)"

# 2. Archive uploaded files volume (video_notes mounted at /app/uploads/video-notes)
# Use plain 'docker exec' to avoid docker compose exec path resolution quirks on Windows/WSL.
echo "=== Starting uploaded files backup (video_notes) ==="
BACKEND_CONTAINER=$(${DOCKER_COMPOSE_CMD} -f "${COMPOSE_FILE}" ps -q backend 2>/dev/null | head -1 || true)
if [ -z "${BACKEND_CONTAINER}" ]; then
  echo "ERROR: Could not determine backend container ID" >&2
  exit 1
fi

docker exec -i "${BACKEND_CONTAINER}" \
  tar -czf - -C /app/uploads/video-notes . > "${FILES_ARCHIVE}"

if [ ! -s "${FILES_ARCHIVE}" ]; then
  echo "ERROR: Files archive is empty or was not created: ${FILES_ARCHIVE}" >&2
  rm -f "${FILES_ARCHIVE}"
  exit 1
fi

echo "SUCCESS: Files archive created at: ${FILES_ARCHIVE}"
echo "Files archive size: $(du -h "${FILES_ARCHIVE}" | cut -f1)"

# 3. Retention: keep the last 14 backups of each artifact, remove older ones
echo "=== Enforcing retention: keeping latest 14 backups ==="
OLD_DB_BACKUPS=$(ls -1t "${BACKUP_DIR}"/backup_*.dump 2>/dev/null | tail -n +15 || true)
if [ -n "${OLD_DB_BACKUPS}" ]; then
  echo "Pruning older database dumps:"
  echo "${OLD_DB_BACKUPS}"
  echo "${OLD_DB_BACKUPS}" | xargs rm -f
else
  echo "No database dumps to prune (14 or fewer)."
fi

OLD_FILE_BACKUPS=$(ls -1t "${BACKUP_DIR}"/video_notes_*.tar.gz 2>/dev/null | tail -n +15 || true)
if [ -n "${OLD_FILE_BACKUPS}" ]; then
  echo "Pruning older video_notes archives:"
  echo "${OLD_FILE_BACKUPS}"
  echo "${OLD_FILE_BACKUPS}" | xargs rm -f
else
  echo "No video_notes archives to prune (14 or fewer)."
fi

# 4. Optional offsite copy via rclone
if [ -n "${RCLONE_REMOTE:-}" ]; then
  if ! command -v rclone >/dev/null 2>&1; then
    echo "ERROR: RCLONE_REMOTE is set, but 'rclone' is not installed." >&2
    exit 1
  fi
  echo "=== Copying backups offsite to '${RCLONE_REMOTE}' ==="
  rclone copy "${BACKUP_FILE}" "${RCLONE_REMOTE}"
  rclone copy "${FILES_ARCHIVE}" "${RCLONE_REMOTE}"
  echo "SUCCESS: Offsite copy completed."
else
  echo "INFO: RCLONE_REMOTE is not set; skipping offsite copy."
fi

echo "=== Backup completed successfully ==="
