#!/usr/bin/env bash
set -euo pipefail

# -----------------------------------------------------------------------------
# Standalone AI Provider Verification Script
# Verifies the external AI provider endpoint, authentication, and chat completion.
# -----------------------------------------------------------------------------

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_ROOT="$(cd "${SCRIPT_DIR}/.." && pwd)"

# 1. Load environment variables from .env if present
if [ -f "${PROJECT_ROOT}/.env" ]; then
  set -a
  # shellcheck disable=SC1091
  source "${PROJECT_ROOT}/.env"
  set +a
fi

PROVIDER="${AI_PROVIDER:-mock}"
BASE_URL="${AI_BASE_URL:-https://api.openai.com/v1}"
API_KEY="${AI_API_KEY:-}"
MODEL="${AI_MODEL:-gpt-3.5-turbo}"

echo "=========================================================="
echo "AI Provider Connectivity Test"
echo "=========================================================="
echo "Provider: ${PROVIDER}"
echo "Model:    ${MODEL}"

# 2. Check mock provider
if [ "${PROVIDER}" = "mock" ]; then
  echo "Provider is configured as 'mock'."
  echo "Status:   SUCCESS (Mock provider is active, free, and operates offline)"
  echo "Latency:  0ms"
  echo "Response: OK (Simulated)"
  exit 0
fi

# 3. Validate live configuration
if [ -z "${BASE_URL}" ]; then
  echo "Error: AI_BASE_URL is not set." >&2
  exit 1
fi

if [ -z "${API_KEY}" ]; then
  echo "Error: AI_API_KEY is not set." >&2
  exit 1
fi

ENDPOINT="${BASE_URL%/}/chat/completions"
echo "Endpoint: ${ENDPOINT}"

# 4. Construct JSON payload
PAYLOAD=$(cat <<EOF
{
  "model": "${MODEL}",
  "messages": [
    {
      "role": "user",
      "content": "Say 'OK' and nothing else."
    }
  ],
  "max_tokens": 10
}
EOF
)

START_TIME=$(date +%s%3N 2>/dev/null || date +%s)

# 5. Dispatch HTTP request with curl
HTTP_RESPONSE=$(curl -s -w "\n%{http_code}" -X POST "${ENDPOINT}" \
  -H "Content-Type: application/json" \
  -H "Authorization: Bearer ${API_KEY}" \
  -d "${PAYLOAD}" \
  --connect-timeout 10 \
  --max-time 30 2>&1) || {
    echo "Error: Failed to connect to AI provider endpoint: ${ENDPOINT}" >&2
    exit 1
}

END_TIME=$(date +%s%3N 2>/dev/null || date +%s)
LATENCY=$(( END_TIME - START_TIME ))

# Parse response body and status code
HTTP_BODY=$(echo "${HTTP_RESPONSE}" | sed '$d')
HTTP_STATUS=$(echo "${HTTP_RESPONSE}" | tail -n 1)

echo "HTTP Status: ${HTTP_STATUS}"
echo "Latency:     ${LATENCY}ms"

# 6. Evaluate HTTP status
if [ "${HTTP_STATUS}" -eq 200 ]; then
  # Extract response text if jq or grep available
  RESPONSE_TEXT=""
  if command -v jq >/dev/null 2>&1; then
    RESPONSE_TEXT=$(echo "${HTTP_BODY}" | jq -r '.choices[0].message.content // empty' 2>/dev/null || true)
  fi
  if [ -z "${RESPONSE_TEXT}" ]; then
    RESPONSE_TEXT="${HTTP_BODY}"
  fi

  echo "Response:    ${RESPONSE_TEXT}"
  echo "=========================================================="
  echo "Status: SUCCESS - AI provider responded successfully."
  exit 0
elif [ "${HTTP_STATUS}" -eq 401 ]; then
  echo "Error: Invalid or rejected API key (401 Unauthorized)." >&2
  echo "Diagnostics: ${HTTP_BODY}" >&2
  exit 1
elif [ "${HTTP_STATUS}" -eq 404 ]; then
  echo "Error: Endpoint or model not found (404 Not Found)." >&2
  echo "Diagnostics: ${HTTP_BODY}" >&2
  exit 1
elif [ "${HTTP_STATUS}" -eq 429 ]; then
  echo "Error: Rate limit or quota exceeded (429 Too Many Requests)." >&2
  echo "Diagnostics: ${HTTP_BODY}" >&2
  exit 1
else
  echo "Error: AI provider returned unexpected HTTP status: ${HTTP_STATUS}" >&2
  echo "Diagnostics: ${HTTP_BODY}" >&2
  exit 1
fi
