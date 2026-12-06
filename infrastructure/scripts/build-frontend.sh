#!/usr/bin/env bash
set -Eeuo pipefail
repository_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$repository_root/frontend"
flutter_command="${FLUTTER_BIN:-flutter}"
: "${KEYCLOAK_PUBLIC_URL:?Source infrastructure/.env first}"
: "${CONTEST_PUBLIC_URL:?Set CONTEST_PUBLIC_URL}"
exec "$flutter_command" build web --release --no-web-resources-cdn \
  "--dart-define=KEYCLOAK_ISSUER=${KEYCLOAK_PUBLIC_URL%/}/realms/snapquest" \
  "--dart-define=CONTEST_API_URL=${CONTEST_PUBLIC_URL%/}"
