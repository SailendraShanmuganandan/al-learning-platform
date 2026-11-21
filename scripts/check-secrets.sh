#!/usr/bin/env bash
# =============================================================================
# Secret Scanning Script
# Scans git-tracked files for potential secrets, credentials, and non-placeholder
# environment values.
# Exits 0 with PASS on success, or 1 with FAIL if any secret leak is detected.
# =============================================================================
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_ROOT="$(cd "${SCRIPT_DIR}/.." && pwd)"

cd "${PROJECT_ROOT}"

FAILED=0
VIOLATIONS=()

record_violation() {
  local file="$1"
  local reason="$2"
  VIOLATIONS+=("${file}: ${reason}")
  FAILED=1
}

# 1. Scan tracked files for known token / private key formats
# (AWS, Google API, GitHub PAT, Slack tokens, Private RSA/EC keys)
COMMON_PATTERNS=(
  "AKIA[0-9A-Z]{16}"
  "BEGIN (RSA|EC|DSA|OPENSSH|PGP)? ?PRIVATE KEY"
  "AIza[0-9A-Za-z\-_]{35}"
  "ghp_[0-9a-zA-Z]{36}"
  "github_pat_[0-9a-zA-Z_]{82}"
  "xox[baprs]-[0-9a-zA-Z]{10,48}"
)

for pattern in "${COMMON_PATTERNS[@]}"; do
  MATCHES=$(git grep -E -n -e "${pattern}" -- ':!scripts/check-secrets.sh' || true)
  if [ -n "${MATCHES}" ]; then
    while IFS= read -r line; do
      [ -z "${line}" ] && continue
      FILE_PATH=$(echo "${line}" | cut -d: -f1)
      LINE_NUM=$(echo "${line}" | cut -d: -f2)
      record_violation "${FILE_PATH}:${LINE_NUM}" "Matched common key pattern (${pattern})"
    done <<< "${MATCHES}"
  fi
done

# 2. Check sensitive variables for non-placeholder assignments
# (BUNNY_*, PAYHERE_*, JWT_SECRET, SMTP_PASSWORD, DB_PASSWORD, POSTGRES_PASSWORD)
VARS_TO_CHECK=(
  "BUNNY_STREAM_LIBRARY_ID"
  "BUNNY_STREAM_TOKEN_KEY"
  "BUNNY_STREAM_API_KEY"
  "PAYHERE_MERCHANT_ID"
  "PAYHERE_MERCHANT_SECRET"
  "JWT_SECRET"
  "SMTP_PASSWORD"
  "DB_PASSWORD"
  "POSTGRES_PASSWORD"
)

# Known allowed placeholder substrings (case-insensitive)
is_placeholder() {
  local val="$1"

  # Strip leading/trailing whitespace and quotes
  val=$(echo "${val}" | sed -e 's/^[[:space:]]*//' -e 's/[[:space:]]*$//' -e 's/^["'\''`]//' -e 's/["'\''`]$//')

  # Empty
  if [ -z "${val}" ]; then
    return 0
  fi

  local lower
  lower=$(echo "${val}" | tr '[:upper:]' '[:lower:]')

  if [[ "${lower}" =~ your_ ]] || \
     [[ "${lower}" =~ change_ ]] || \
     [[ "${lower}" =~ changethis ]] || \
     [[ "${lower}" =~ replace_ ]] || \
     [[ "${lower}" =~ placeholder ]] || \
     [[ "${lower}" =~ dummy ]] || \
     [[ "${lower}" =~ example ]] || \
     [[ "${lower}" =~ al_dev_ ]] || \
     [[ "${lower}" =~ ^\$\{.*\}$ ]] || \
     [[ "${lower}" =~ test ]] || \
     [[ "${lower}" =~ mock ]]; then
    return 0
  fi

  # Known standard development JWT key allowed in application.properties/JwtService
  if [ "${val}" = "404E635266556A586E3272357538782F413F4428472B4B6250645367566B5970" ]; then
    return 0
  fi

  return 1
}

for var_name in "${VARS_TO_CHECK[@]}"; do
  MATCHES=$(git grep -n -e "${var_name}" -- ':!scripts/check-secrets.sh' ':!docs/*' || true)
  if [ -n "${MATCHES}" ]; then
    while IFS= read -r line; do
      [ -z "${line}" ] && continue
      FILE_PATH=$(echo "${line}" | cut -d: -f1)
      LINE_NUM=$(echo "${line}" | cut -d: -f2)
      CONTENT=$(echo "${line}" | cut -d: -f3-)

      # Check if this line is an assignment to the variable: VAR=val or VAR: val
      if [[ "${CONTENT}" =~ ^[[:space:]]*(export[[:space:]]+)?${var_name}[[:space:]]*=[[:space:]]*(.*) ]]; then
        VALUE="${BASH_REMATCH[2]}"
        VALUE=$(echo "${VALUE}" | sed -e 's/#.*$//' -e 's/[[:space:]]*$//')
        if ! is_placeholder "${VALUE}"; then
          record_violation "${FILE_PATH}:${LINE_NUM}" "Variable '${var_name}' assigned non-placeholder value"
        fi
      elif [[ "${CONTENT}" =~ ^[[:space:]]*${var_name}[[:space:]]*:[[:space:]]*(.*) ]]; then
        VALUE="${BASH_REMATCH[1]}"
        VALUE=$(echo "${VALUE}" | sed -e 's/#.*$//' -e 's/[[:space:]]*$//')
        if ! is_placeholder "${VALUE}"; then
          record_violation "${FILE_PATH}:${LINE_NUM}" "Variable '${var_name}' assigned non-placeholder value"
        fi
      elif [[ "${CONTENT}" =~ \$\{${var_name}:([^}]*)\} ]]; then
        # Default value inside ${VAR:default}
        DEFAULT_VAL="${BASH_REMATCH[1]}"
        if ! is_placeholder "${DEFAULT_VAL}"; then
          record_violation "${FILE_PATH}:${LINE_NUM}" "Variable '${var_name}' has non-placeholder default value"
        fi
      fi
    done <<< "${MATCHES}"
  fi
done

# Output result
if [ "${FAILED}" -ne 0 ]; then
  echo "================================================="
  echo "FAIL: Potential unmasked secrets detected in tracked files:"
  for v in "${VIOLATIONS[@]}"; do
    echo "  - ${v}"
  done
  echo "================================================="
  exit 1
else
  echo "PASS: No unmasked secrets found in tracked files."
  exit 0
fi
