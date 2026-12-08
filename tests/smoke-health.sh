#!/usr/bin/env bash
set -Eeuo pipefail

contest_url="${CONTEST_BASE_URL:-http://localhost:${CONTEST_HTTP_PORT:-8081}}"
evaluation_url="${EVALUATION_BASE_URL:-http://localhost:${EVALUATION_HTTP_PORT:-8082}}"
attempts="${HEALTH_ATTEMPTS:-60}"
delay="${HEALTH_DELAY_SECONDS:-2}"

check_health() {
    local service="$1" base_url="$2" path="$3" attempt response
    for ((attempt = 1; attempt <= attempts; attempt++)); do
        if response="$(curl --fail --silent --show-error --connect-timeout 2 --max-time 5 \
            "$base_url$path" 2>/dev/null)" \
            && printf '%s' "$response" | python3 -c \
                'import json, sys; sys.exit(0 if json.load(sys.stdin).get("status") == "UP" else 1)' \
                2>/dev/null; then
            printf 'PASS %s %s\n' "$service" "$path"
            return 0
        fi
        if ((attempt < attempts)); then
            sleep "$delay"
        fi
    done
    printf 'FAIL %s %s%s after %s attempts\n' "$service" "$base_url" "$path" "$attempts" >&2
    return 1
}

for path in /actuator/health /actuator/health/liveness /actuator/health/readiness; do
    check_health contest-service "$contest_url" "$path"
    check_health evaluation-service "$evaluation_url" "$path"
done
