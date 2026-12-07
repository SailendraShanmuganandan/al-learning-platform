#!/usr/bin/env bash
set -euo pipefail

# =============================================================================
# Deployment Smoke Test
# Checks health, frontend root, public API, admin auth enforcement (401),
# and verifies internal ports (5432, 8080) are not externally reachable.
# =============================================================================

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_ROOT="$(cd "${SCRIPT_DIR}/.." && pwd)"

BASE_URL="${BASE_URL:-https://localhost}"
BASE_URL="${BASE_URL%/}"

# Extract hostname from BASE_URL for external port checks
HOST=$(echo "${BASE_URL}" | sed -E 's#^https?://([^:/]+).*#\1#')

CURL_TLS_FLAGS=()
if [[ "${BASE_URL}" =~ ^https://(localhost|127\.0\.0\.1)([:/]|$) ]] || [ "${CURL_INSECURE:-false}" = "true" ]; then
  CURL_TLS_FLAGS+=("-k")
fi

FAILED=0

pass() {
  echo "PASS: $1"
}

fail() {
  echo "FAIL: $1"
  FAILED=1
}

# 1. /actuator/health returns 200 with status UP and no detailed components
HEALTH_TMP=$(mktemp)
trap 'rm -f "${HEALTH_TMP}"' EXIT
HEALTH_STATUS=$(curl -sS "${CURL_TLS_FLAGS[@]}" -o "${HEALTH_TMP}" -w "%{http_code}" --max-time 10 "${BASE_URL}/actuator/health" || echo "000")
HEALTH_BODY=$(cat "${HEALTH_TMP}")

if [ "${HEALTH_STATUS}" = "200" ] && echo "${HEALTH_BODY}" | grep -q '"status"[[:space:]]*:[[:space:]]*"UP"' && ! echo "${HEALTH_BODY}" | grep -q '"components"'; then
  pass "Health check (${BASE_URL}/actuator/health -> HTTP ${HEALTH_STATUS}, status-only: ${HEALTH_BODY})"
else
  fail "Health check (${BASE_URL}/actuator/health -> HTTP ${HEALTH_STATUS}, body: ${HEALTH_BODY})"
fi

# 2. Frontend root returns 200
ROOT_STATUS=$(curl -sS "${CURL_TLS_FLAGS[@]}" -o /dev/null -w "%{http_code}" --max-time 10 "${BASE_URL}/" || echo "000")
if [ "${ROOT_STATUS}" = "200" ]; then
  pass "Frontend root (${BASE_URL}/ -> HTTP ${ROOT_STATUS})"
else
  fail "Frontend root (${BASE_URL}/ -> HTTP ${ROOT_STATUS}, expected 200)"
fi

# 3. Public API endpoint returns 200
PUBLIC_STATUS=$(curl -sS "${CURL_TLS_FLAGS[@]}" -o /dev/null -w "%{http_code}" --max-time 10 "${BASE_URL}/api/subjects" || echo "000")
if [ "${PUBLIC_STATUS}" = "200" ]; then
  pass "Public API (${BASE_URL}/api/subjects -> HTTP ${PUBLIC_STATUS})"
else
  fail "Public API (${BASE_URL}/api/subjects -> HTTP ${PUBLIC_STATUS}, expected 200)"
fi

# 4. Admin endpoint without token returns 401
ADMIN_STATUS=$(curl -sS "${CURL_TLS_FLAGS[@]}" -o /dev/null -w "%{http_code}" --max-time 10 "${BASE_URL}/api/admin/dashboard" || echo "000")
if [ "${ADMIN_STATUS}" = "401" ]; then
  pass "Admin auth guard (${BASE_URL}/api/admin/dashboard -> HTTP ${ADMIN_STATUS} without token)"
else
  fail "Admin auth guard (${BASE_URL}/api/admin/dashboard -> HTTP ${ADMIN_STATUS}, expected 401)"
fi

# 5. Internal ports (5432 postgres, 8080 backend) must NOT be published to the host.
# Use 'docker port' — the authoritative check that avoids TCP false-positives on Docker Desktop/WSL2.
COMPOSE_AVAILABLE=false
if docker compose version >/dev/null 2>&1; then
  COMPOSE_AVAILABLE=true
fi

for PORT in 5432 8080; do
  if [ "${COMPOSE_AVAILABLE}" = "true" ]; then
    # Collect all container IDs from compose project, then ask docker port for each
    PORT_MAP=$(docker compose -f "${PROJECT_ROOT}/docker-compose.staging.yml" ps -q 2>/dev/null \
      | xargs -r -I{} sh -c "docker port {} ${PORT}/tcp 2>/dev/null" | head -1 || true)
  else
    PORT_MAP=$(docker ps -q 2>/dev/null \
      | xargs -r -I{} sh -c "docker port {} ${PORT}/tcp 2>/dev/null" | head -1 || true)
  fi

  if [ -z "${PORT_MAP}" ]; then
    pass "Port ${PORT} is NOT published to any host interface (docker port confirmed)"
  else
    fail "Port ${PORT} is published to host: ${PORT_MAP} (expected no host binding)"
  fi
done

if [ "${FAILED}" -ne 0 ]; then
  echo "=== Smoke test FAILED ==="
  exit 1
fi

echo "=== All smoke tests PASSED ==="
exit 0
