#!/usr/bin/env bash
# The official PostgreSQL entrypoint runs this only for an EMPTY data volume.
set -Eeuo pipefail

create_component_database() {
    local database_name="$1" database_user="$2" password_file="$3"
    local database_password
    database_password="$(cat "$password_file")"
    if [[ -z "$database_password" ]]; then
        printf 'Empty password for database %s\n' "$database_name" >&2
        exit 1
    fi

    # psql quoted variables escape both identifiers and password literals.
    psql --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" \
        --set=ON_ERROR_STOP=1 \
        --set=db_name="$database_name" --set=db_user="$database_user" \
        --set=db_password="$database_password" <<'SQL'
CREATE ROLE :"db_user" WITH LOGIN PASSWORD :'db_password'
    NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION;
CREATE DATABASE :"db_name" OWNER :"db_user";
REVOKE ALL ON DATABASE :"db_name" FROM PUBLIC;
GRANT CONNECT, TEMPORARY ON DATABASE :"db_name" TO :"db_user";
SQL

    psql --username "$POSTGRES_USER" --dbname "$database_name" \
        --set=ON_ERROR_STOP=1 --set=db_user="$database_user" <<'SQL'
REVOKE ALL ON SCHEMA public FROM PUBLIC;
GRANT USAGE, CREATE ON SCHEMA public TO :"db_user";
SQL
}

# Application roles must not inherit CONNECT to the maintenance/template DBs.
psql --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" --set=ON_ERROR_STOP=1 <<'SQL'
REVOKE CONNECT ON DATABASE postgres FROM PUBLIC;
REVOKE CONNECT ON DATABASE template1 FROM PUBLIC;
SQL

create_component_database "$CONTEST_DB_NAME" "$CONTEST_DB_USER" /run/secrets/contest_db_password
create_component_database "$EVALUATION_DB_NAME" "$EVALUATION_DB_USER" /run/secrets/evaluation_db_password
create_component_database "$KEYCLOAK_DB_NAME" "$KEYCLOAK_DB_USER" /run/secrets/keycloak_db_password
