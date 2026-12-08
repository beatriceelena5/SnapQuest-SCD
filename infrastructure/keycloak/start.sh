#!/usr/bin/env bash
set -Eeuo pipefail

# Keycloak doesn't read these Docker Secrets directly as *_FILE settings.
export KC_DB_PASSWORD="$(cat /run/secrets/keycloak_db_password)"
export KC_BOOTSTRAP_ADMIN_PASSWORD="$(cat /run/secrets/keycloak_admin_password)"

# Local laboratory stack. HTTP/start-dev is not a production deployment.
exec /opt/keycloak/bin/kc.sh start-dev --import-realm
