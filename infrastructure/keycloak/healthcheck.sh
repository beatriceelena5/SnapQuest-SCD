#!/usr/bin/env bash
set -Eeuo pipefail

# The official Keycloak image has no curl; Bash supports TCP sockets.
exec 3<>/dev/tcp/127.0.0.1/9000
printf 'HEAD /health/ready HTTP/1.0\r\nHost: localhost\r\n\r\n' >&3
IFS= read -r status <&3
[[ "$status" == *" 200 "* ]]
