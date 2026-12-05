#!/bin/sh
set -eu

export MINIO_ROOT_USER="$(cat "${MINIO_ROOT_USER_FILE:?Set MINIO_ROOT_USER_FILE}")"
export MINIO_ROOT_PASSWORD="$(cat "${MINIO_ROOT_PASSWORD_FILE:?Set MINIO_ROOT_PASSWORD_FILE}")"
test -n "$MINIO_ROOT_USER"
test -n "$MINIO_ROOT_PASSWORD"

exec /usr/local/bin/minio "$@"
