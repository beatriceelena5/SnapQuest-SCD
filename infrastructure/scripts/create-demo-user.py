#!/usr/bin/env python3
"""Create a local demo or random identity without printing credentials."""
import argparse
import getpass
import json
import os
import secrets
import stat
import sys
import warnings
from pathlib import Path
from urllib.error import HTTPError, URLError

from keycloak_admin import KeycloakAdmin, ROOT, ROLES, UserAlreadyExistsError


def read_password_file(path):
    """Read an owner-only regular file, without following symbolic links."""
    descriptor = os.open(path, os.O_RDONLY | os.O_NOFOLLOW | os.O_NONBLOCK)
    with os.fdopen(descriptor, "r", encoding="utf-8") as source:
        metadata = os.fstat(source.fileno())
        if not stat.S_ISREG(metadata.st_mode) or metadata.st_uid != os.getuid():
            raise ValueError("The password file must be a regular file owned by the current user.")
        if stat.S_IMODE(metadata.st_mode) & 0o077:
            raise ValueError("The password file must have owner-only permissions; use chmod 600.")
        try:
            password = source.read().removesuffix("\n").removesuffix("\r")
        except UnicodeError:
            raise ValueError("The password file must contain valid UTF-8 text.") from None
    if not password.strip() or any(character in password for character in ("\n", "\r", "\0")):
        raise ValueError("The password file must contain one non-empty line.")
    return password


def prompt_password():
    if not sys.stdin.isatty():
        raise ValueError("A secure interactive terminal is required; otherwise use --password-file.")
    try:
        # Fail before getpass can fall back to input that echoes the password.
        with warnings.catch_warnings():
            warnings.simplefilter("error", getpass.GetPassWarning)
            password = getpass.getpass("Local demo password (hidden): ")
            confirmation = getpass.getpass("Confirm local demo password (hidden): ")
    except getpass.GetPassWarning:
        raise ValueError("Secure terminal input is unavailable; use --password-file.") from None
    if not password.strip():
        raise ValueError("The demo password must not be empty.")
    if password != confirmation:
        raise ValueError("The passwords do not match; no account was created.")
    return password


def save_identity(identity):
    directory = ROOT / "infrastructure/.secrets"
    if directory.is_symlink():
        raise ValueError("The local credential directory must not be a symbolic link.")
    directory.mkdir(mode=0o700, parents=True, exist_ok=True)
    if directory.stat().st_uid != os.getuid():
        raise ValueError("The local credential directory must be owned by the current user.")
    directory.chmod(0o700)
    path = directory / ("demo-user-" + identity["id"] + ".json")
    descriptor = os.open(path, os.O_WRONLY | os.O_CREAT | os.O_EXCL | os.O_NOFOLLOW, 0o600)
    with os.fdopen(descriptor, "w", encoding="utf-8") as output:
        json.dump(identity, output, indent=2)
    return path


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__, allow_abbrev=False)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--demo", action="store_true", help="Use exactly one role as the local demo username.")
    mode.add_argument("--username", help="Use a custom username with a generated random password.")
    parser.add_argument("--role", action="append", choices=ROLES,
                        help="Demo: exactly one role is required. Random mode: repeat as needed; default participant.")
    parser.add_argument("--password-file", type=Path,
                        help="Demo only: read one password from an owner-only private file instead of prompting.")
    arguments, unsupported = parser.parse_known_args(argv)
    if unsupported:
        # Do not echo values accidentally passed as password/token arguments.
        parser.error("Unsupported arguments. Use --help; passwords require the hidden prompt or --password-file.")
    if arguments.demo and len(arguments.role or []) != 1:
        parser.error("--demo requires exactly one --role.")
    if arguments.password_file is not None and not arguments.demo:
        parser.error("--password-file is only available with --demo.")

    roles = arguments.role or ["participant"]
    username = roles[0] if arguments.demo else (arguments.username or "snapquest-demo-" + secrets.token_hex(4))
    identity = None
    try:
        admin = KeycloakAdmin()
        # Check before prompting; create_user repeats this check to handle races.
        if admin.user_exists(username):
            raise UserAlreadyExistsError(
                f"Username '{username}' already exists; its password and roles were not changed.")
        if arguments.demo:
            password = read_password_file(arguments.password_file) if arguments.password_file is not None else prompt_password()
            identity = admin.create_user(username, roles, password=password)
        else:
            identity = admin.create_user(username, roles)
        path = save_identity(identity)
    except UserAlreadyExistsError as error:
        parser.exit(1, f"Error: {error}\nUse its current credentials, or choose another --username without --demo.\n")
    except FileNotFoundError:
        parser.exit(1, "Error: a required private file was not found. Check KEYCLOAK_ADMIN_PASSWORD_FILE and --password-file.\n")
    except HTTPError as error:
        parser.exit(1, f"Error: Keycloak authentication failed (HTTP {error.code}). Check the existing administrator credentials.\n")
    except URLError:
        parser.exit(1, "Error: Keycloak could not be reached. Check KEYCLOAK_PUBLIC_URL and the running instance.\n")
    except OSError:
        message = "Error: a private file could not be accessed. Check its ownership, permissions and path."
        if identity is not None:
            message += " The new account was created, but its credentials were not saved; review it in Keycloak before retrying."
        parser.exit(1, message + "\n")
    except (RuntimeError, ValueError) as error:
        message = f"Error: {error}"
        if identity is not None:
            message += " The new account was created, but its credentials were not saved; review it in Keycloak before retrying."
        parser.exit(1, message + "\n")
    except (EOFError, KeyboardInterrupt):
        parser.exit(1, "\nAccount setup interrupted. Review Keycloak before retrying.\n")

    print("Created Keycloak user:", identity["username"])
    print("Assigned SnapQuest roles:", ", ".join(identity["roles"]))
    print("Private credentials file:", path)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
