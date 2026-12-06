#!/usr/bin/env bash
# Generate local credential files. This script never prints their values.
set -Eeuo pipefail
umask 077

repository_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
secret_directory="${SNAPQUEST_SECRET_FILES_DIR:-$repository_root/infrastructure/.secrets}"
mkdir -p "$secret_directory"
chmod 700 "$secret_directory"

for name in postgres_admin_password contest_db_password evaluation_db_password \
    keycloak_db_password keycloak_admin_password redis_password minio_root_password; do
    if [[ ! -e "$secret_directory/$name" ]]; then
        openssl rand -hex 32 > "$secret_directory/$name"
    fi
    test -s "$secret_directory/$name"
    chmod 600 "$secret_directory/$name"
    printf 'Prepared: %s\n' "$name"
done

if [[ ! -e "$secret_directory/minio_root_user" ]]; then
    printf '%s\n' 'snapquest' > "$secret_directory/minio_root_user"
fi
test -s "$secret_directory/minio_root_user"
chmod 600 "$secret_directory/minio_root_user"
printf 'Prepared: minio_root_user\n'
printf 'Existing files were preserved. Register these files as Docker Secrets before deployment.\n'
