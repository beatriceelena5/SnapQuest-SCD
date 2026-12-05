#!/usr/bin/env python3
"""Create a real demo identity; save its generated credentials in ignored storage."""
import argparse
import json
import os
import secrets
from pathlib import Path
from keycloak_admin import KeycloakAdmin, ROOT, ROLES

parser = argparse.ArgumentParser()
parser.add_argument("--username", default="snapquest-demo-" + secrets.token_hex(4))
parser.add_argument("--role", action="append", choices=ROLES)
arguments = parser.parse_args()
identity = KeycloakAdmin().create_user(arguments.username, arguments.role or ["participant"])
directory = ROOT / "infrastructure/.secrets"
directory.mkdir(mode=0o700, parents=True, exist_ok=True)
path = directory / ("demo-user-" + identity["id"] + ".json")
descriptor = os.open(path, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
with os.fdopen(descriptor, "w") as output:
    json.dump(identity, output, indent=2)
print("Created Keycloak user:", identity["username"])
print("Private credentials file:", path)
