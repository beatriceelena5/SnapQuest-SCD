#!/bin/sh
set -eu

redis_password="$(cat /run/secrets/redis_password)"
test -n "$redis_password"

# Reuse the official entrypoint to drop privileges before starting Redis.
exec /usr/local/bin/docker-entrypoint.sh redis-server \
    --appendonly yes --requirepass "$redis_password"
