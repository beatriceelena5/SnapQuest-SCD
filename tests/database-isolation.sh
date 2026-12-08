#!/usr/bin/env bash
set -Eeuo pipefail

stack_name="${STACK_NAME:-snapquest}"
postgres_container="$(docker ps --quiet \
    --filter "label=com.docker.swarm.service.name=${stack_name}_postgres")"
if [[ -z "$postgres_container" || "$postgres_container" == *$'\n'* ]]; then
    printf 'Expected exactly one running PostgreSQL container for stack %s.\n' "$stack_name" >&2
    exit 1
fi

docker exec -i "$postgres_container" /bin/bash -s <<'CHECK_DATABASES'
set -Eeuo pipefail

check_role() {
    local role="$1" own_database="$2" password_file="$3"
    local result database error
    export PGPASSWORD="$(cat "$password_file")"

    result="$(psql -X --no-password --host=127.0.0.1 --username="$role" \
        --dbname="$own_database" --tuples-only --no-align --set=ON_ERROR_STOP=1 \
        --command="SELECT current_database() || '|' || current_user;")"
    [[ "$result" == "$own_database|$role" ]]
    printf 'PASS %s connects to %s\n' "$role" "$own_database"

    result="$(psql -X --no-password --host=127.0.0.1 --username="$role" \
        --dbname="$own_database" --tuples-only --no-align --set=ON_ERROR_STOP=1 \
        --command='SELECT rolsuper OR rolcreatedb OR rolcreaterole OR rolreplication OR rolbypassrls FROM pg_roles WHERE rolname = current_user;')"
    [[ "$result" == f ]]
    printf 'PASS %s has no administrative privileges\n' "$role"

    for database in "$CONTEST_DB_NAME" "$EVALUATION_DB_NAME" "$KEYCLOAK_DB_NAME" postgres template1; do
        [[ "$database" == "$own_database" ]] && continue
        if error="$(psql -X --no-password --host=127.0.0.1 --username="$role" \
            --dbname="$database" --set=ON_ERROR_STOP=1 --command='SELECT 1;' 2>&1)"; then
            printf 'FAIL %s unexpectedly accessed %s\n' "$role" "$database" >&2
            exit 1
        fi
        if [[ "$error" != *"permission denied for database"* ]]; then
            printf 'FAIL unexpected connection failure for %s / %s\n' "$role" "$database" >&2
            exit 1
        fi
        printf 'PASS %s denied access to %s\n' "$role" "$database"
    done
    unset PGPASSWORD
}

check_role "$CONTEST_DB_USER" "$CONTEST_DB_NAME" /run/secrets/contest_db_password
check_role "$EVALUATION_DB_USER" "$EVALUATION_DB_NAME" /run/secrets/evaluation_db_password
check_role "$KEYCLOAK_DB_USER" "$KEYCLOAK_DB_NAME" /run/secrets/keycloak_db_password
CHECK_DATABASES
