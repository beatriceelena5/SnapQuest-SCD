#!/usr/bin/env bash
set -Eeuo pipefail

repository_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
base_url="${CONTEST_BASE_URL:-http://localhost:${CONTEST_HTTP_PORT:-8081}}"
check_directory="$(mktemp -d "${TMPDIR:-/tmp}/snapquest-swagger-check.XXXXXX")"
trap 'rm -rf "$check_directory"' EXIT
curl_arguments=(--fail --silent --show-error --connect-timeout 3 --max-time 15)

curl "${curl_arguments[@]}" "$base_url/openapi/contest-api.yaml" \
    --output "$check_directory/contract.yaml"
python3 - "$repository_root/contest-service/src/main/openapi/contest-api.yaml" "$check_directory/contract.yaml" <<'PY'
import os
from pathlib import Path
import sys
issuer = os.getenv('KEYCLOAK_ISSUER_URI', os.getenv('KEYCLOAK_PUBLIC_URL', 'http://localhost:8080').rstrip('/') + '/realms/snapquest')
expected = Path(sys.argv[1]).read_text().replace('https://keycloak.invalid/realms/snapquest', issuer)
assert Path(sys.argv[2]).read_text() == expected
PY
printf 'PASS served OpenAPI preserves the contract and configures public OIDC URLs\n'

curl "${curl_arguments[@]}" "$base_url/v3/api-docs/swagger-config" \
    --output "$check_directory/swagger-config.json"
python3 - "$check_directory/swagger-config.json" <<'PY'
import json
import sys
with open(sys.argv[1]) as document:
    configuration = json.load(document)
assert configuration.get('url') == '/openapi/contest-api.yaml', configuration.get('url')
PY
printf 'PASS Swagger UI configuration points to the YAML contract\n'

curl "${curl_arguments[@]}" --location "$base_url/swagger-ui.html" \
    --output "$check_directory/swagger-ui.html"
python3 - "$check_directory/swagger-ui.html" <<'PY'
from pathlib import Path
import sys
assert 'id="swagger-ui"' in Path(sys.argv[1]).read_text()
PY
printf 'PASS Swagger UI HTML is accessible through its configured URL\n'

for asset in swagger-ui-bundle.js swagger-initializer.js; do
    curl "${curl_arguments[@]}" "$base_url/swagger-ui/$asset" --output /dev/null
    printf 'PASS Swagger UI asset %s\n' "$asset"
done
