#!/usr/bin/env python3
"""Offline account-setup tests. No running Keycloak or Docker changes are needed."""
import contextlib
import getpass
import importlib.util
import io
import json
import os
from pathlib import Path
import secrets
import tempfile
import unittest
from unittest.mock import Mock, patch
from urllib.error import HTTPError, URLError
from uuid import uuid4

import keycloak_admin
from keycloak_admin import KeycloakAdmin, KeycloakRequestError, ROLES, UserAlreadyExistsError

specification = importlib.util.spec_from_file_location("demo_user_cli", Path(__file__).with_name("create-demo-user.py"))
cli = importlib.util.module_from_spec(specification)
specification.loader.exec_module(cli)


class AccountCreationTests(unittest.TestCase):
    def setUp(self):
        self.admin = object.__new__(KeycloakAdmin)
        self.admin.base = "http://keycloak.example.invalid"
        self.admin.realm_path = "/admin/realms/snapquest"
        self.admin.token = secrets.token_urlsafe(24)
        self.admin.get = Mock(return_value=[])
        self.identifier = str(uuid4())
        self.admin.request = Mock(return_value=(None, {"Location": self.admin.realm_path + "/users/" + self.identifier}))
        self.admin.set_roles = Mock()

    def test_explicit_password_uses_existing_user_representation_and_roles(self):
        password = secrets.token_urlsafe(16)
        result = self.admin.create_user("organizer", ["organizer"], password=password)
        method, path, body = self.admin.request.call_args.args
        self.assertEqual((method, path), ("POST", "/admin/realms/snapquest/users"))
        self.assertEqual(body["username"], "organizer")
        self.assertEqual(body["credentials"], [{"type": "password", "value": password, "temporary": False}])
        self.assertEqual(body["requiredActions"], [])
        self.assertTrue(body["enabled"])
        self.assertEqual(result["password"], password)
        self.admin.set_roles.assert_called_once_with(self.identifier, ["organizer"])

    def test_default_and_positional_email_calls_keep_random_credentials(self):
        first = self.admin.create_user("random-first", ["participant"], "first@example.invalid")
        second = self.admin.create_user("random-second", [])
        self.assertNotEqual(first["password"], second["password"])
        self.assertGreaterEqual(len(first["password"]), 24)
        self.assertEqual(first["email"], "first@example.invalid")
        self.assertEqual(second["roles"], [])  # Existing authorization tests need role-less users.

    def test_existing_user_causes_no_write_or_role_assignment(self):
        self.admin.get.return_value = [{"id": self.identifier, "username": "organizer"}]
        with self.assertRaises(UserAlreadyExistsError):
            self.admin.create_user("organizer", ["organizer"], password=secrets.token_urlsafe(16))
        self.admin.get.assert_called_once_with("/users?username=organizer&exact=true")
        self.admin.request.assert_not_called()
        self.admin.set_roles.assert_not_called()

    def test_conflict_after_lookup_does_not_reset_the_winning_account(self):
        self.admin.request.side_effect = KeycloakRequestError("POST", self.admin.realm_path + "/users", 409)
        with self.assertRaises(UserAlreadyExistsError):
            self.admin.create_user("organizer", ["organizer"])
        self.assertEqual(self.admin.request.call_count, 1)
        self.admin.set_roles.assert_not_called()

    def test_other_http_failures_are_not_misreported_as_duplicates(self):
        self.admin.request.side_effect = KeycloakRequestError("POST", self.admin.realm_path + "/users", 400)
        with self.assertRaises(KeycloakRequestError) as failure:
            self.admin.create_user("organizer", ["organizer"])
        self.assertEqual(failure.exception.status, 400)
        self.admin.set_roles.assert_not_called()

    def test_unknown_roles_and_empty_passwords_are_rejected_before_creation(self):
        for roles, password in [(["unknown"], None), (["organizer"], " \n")]:
            with self.subTest(roles=roles), self.assertRaises(ValueError):
                self.admin.create_user("organizer", roles, password=password)
        self.admin.get.assert_not_called()
        self.admin.request.assert_not_called()

    def test_partial_role_failure_is_explicit_and_never_resets_credentials(self):
        password = secrets.token_urlsafe(16)
        self.admin.set_roles.side_effect = KeycloakRequestError("POST", "/roles", 503)
        with self.assertRaisesRegex(RuntimeError, "was created, but its roles could not be assigned") as failure:
            self.admin.create_user("organizer", ["organizer"], password=password)
        self.assertNotIn(password, str(failure.exception))
        self.assertEqual(self.admin.request.call_count, 1)

    def test_http_errors_never_expose_response_body_or_bearer_token(self):
        self.admin.request = KeycloakAdmin.request.__get__(self.admin)
        password = secrets.token_urlsafe(16)
        error = HTTPError(self.admin.base + "/users", 409, "Conflict", {}, io.BytesIO(password.encode()))
        with patch.object(keycloak_admin, "urlopen", side_effect=error):
            with self.assertRaises(KeycloakRequestError) as failure:
                self.admin.request("POST", "/users", {"credentials": password})
        self.assertNotIn(password, str(failure.exception))
        self.assertNotIn(self.admin.token, str(failure.exception))
        self.assertEqual(failure.exception.status, 409)


class DemoCliTests(unittest.TestCase):
    def setUp(self):
        temporary = tempfile.TemporaryDirectory(prefix="snapquest-demo-test-")
        self.addCleanup(temporary.cleanup)
        self.root = Path(temporary.name)
        self.root_patch = patch.object(cli, "ROOT", self.root)
        self.root_patch.start()
        self.addCleanup(self.root_patch.stop)
        self.admin = Mock()
        self.admin.user_exists.return_value = False
        self.admin.create_user.side_effect = lambda username, roles, **options: {
            "id": str(uuid4()), "username": username, "password": options.get("password", secrets.token_urlsafe(24)),
            "email": username + "@example.invalid", "roles": roles,
        }
        admin_patch = patch.object(cli, "KeycloakAdmin", return_value=self.admin)
        self.factory = admin_patch.start()
        self.addCleanup(admin_patch.stop)

    def invoke(self, arguments):
        output, error = io.StringIO(), io.StringIO()
        with contextlib.redirect_stdout(output), contextlib.redirect_stderr(error):
            try:
                code = cli.main(arguments)
            except SystemExit as result:
                code = result.code
        return code, output.getvalue(), error.getvalue()

    def private_file(self, content):
        path = self.root / "input-password"
        path.write_text(content, encoding="utf-8")
        path.chmod(0o600)
        return path

    def test_all_four_demo_names_and_hidden_prompt_with_owner_only_output(self):
        for role in ROLES:
            with self.subTest(role=role):
                password = secrets.token_urlsafe(16)
                with patch.object(cli.sys.stdin, "isatty", return_value=True), patch.object(cli.getpass, "getpass", side_effect=[password, password]):
                    code, output, error = self.invoke(["--demo", "--role", role])
                self.assertEqual(code, 0, error)
                self.admin.create_user.assert_called_with(role, [role], password=password)
                self.assertNotIn(password, output + error)
        directory = self.root / "infrastructure/.secrets"
        self.assertEqual(directory.stat().st_mode & 0o777, 0o700)
        files = list(directory.glob("demo-user-*.json"))
        self.assertEqual(len(files), 4)
        self.assertEqual({json.loads(path.read_text())["username"] for path in files}, set(ROLES))
        self.assertTrue(all(path.stat().st_mode & 0o777 == 0o600 for path in files))

    def test_private_password_file_is_used_without_prompting(self):
        password = secrets.token_urlsafe(16)
        path = self.private_file(password + "\n")
        with patch.object(cli.getpass, "getpass") as prompt:
            code, output, error = self.invoke(["--demo", "--role", "organizer", "--password-file", str(path)])
        self.assertEqual(code, 0, error)
        prompt.assert_not_called()
        self.admin.create_user.assert_called_once_with("organizer", ["organizer"], password=password)
        identity = json.loads(next((self.root / "infrastructure/.secrets").glob("*.json")).read_text())
        self.assertEqual(identity["password"], password)
        self.assertNotIn(password, output + error)

    def test_existing_demo_user_exits_without_prompt_or_writes(self):
        self.admin.user_exists.return_value = True
        with patch.object(cli.getpass, "getpass") as prompt:
            code, _, error = self.invoke(["--demo", "--role", "organizer"])
        self.assertEqual(code, 1)
        self.assertIn("already exists", error)
        self.assertIn("password and roles were not changed", error)
        prompt.assert_not_called()
        self.admin.create_user.assert_not_called()
        self.assertFalse((self.root / "infrastructure/.secrets").exists())

    def test_racing_duplicate_is_also_reported_without_saved_credentials(self):
        self.admin.create_user.side_effect = UserAlreadyExistsError("Account already exists; no credentials changed.")
        password = secrets.token_urlsafe(16)
        path = self.private_file(password)
        code, output, error = self.invoke(["--demo", "--role", "organizer", "--password-file", str(path)])
        self.assertEqual(code, 1)
        self.assertNotIn(password, output + error)
        self.assertFalse((self.root / "infrastructure/.secrets").exists())

    def test_random_default_custom_username_and_multiple_roles_remain_supported(self):
        for arguments in ([], ["--username", "test-custom", "--role", "organizer", "--role", "participant"]):
            with self.subTest(arguments=arguments), patch.object(cli.getpass, "getpass") as prompt:
                code, _, error = self.invoke(arguments)
                self.assertEqual(code, 0, error)
                prompt.assert_not_called()
                call = self.admin.create_user.call_args
                self.assertEqual(call.kwargs, {})
                if arguments:
                    self.assertEqual(call.args, ("test-custom", ["organizer", "participant"]))
                else:
                    self.assertTrue(call.args[0].startswith("snapquest-demo-"))
                    self.assertEqual(call.args[1], ["participant"])

    def test_invalid_mode_combinations_fail_before_connecting(self):
        for arguments in (["--demo"], ["--demo", "--role", "organizer", "--role", "participant"],
                          ["--demo", "--username", "other", "--role", "organizer"], ["--password-file", "unused"]):
            with self.subTest(arguments=arguments):
                self.assertEqual(self.invoke(arguments)[0], 2)
        self.factory.assert_not_called()

    def test_password_or_token_arguments_are_rejected_without_echoing_values(self):
        for option in ("--password", "--access-token"):
            with self.subTest(option=option):
                private = secrets.token_urlsafe(16)
                code, output, error = self.invoke(["--demo", "--role", "organizer", option, private])
                self.assertEqual(code, 2)
                self.assertNotIn(private, output + error)
        self.factory.assert_not_called()

    def test_mismatch_and_noninteractive_prompt_do_not_create_accounts(self):
        password, other = secrets.token_urlsafe(16), secrets.token_urlsafe(16)
        with patch.object(cli.sys.stdin, "isatty", return_value=True), patch.object(cli.getpass, "getpass", side_effect=[password, other]):
            code, output, error = self.invoke(["--demo", "--role", "organizer"])
        self.assertEqual(code, 1)
        self.assertIn("do not match", error)
        self.assertNotIn(password, output + error)
        with patch.object(cli.sys.stdin, "isatty", return_value=False):
            self.assertEqual(self.invoke(["--demo", "--role", "organizer"])[0], 1)
        self.admin.create_user.assert_not_called()

    def test_insecure_getpass_fallback_is_rejected(self):
        with patch.object(cli.sys.stdin, "isatty", return_value=True), patch.object(cli.getpass, "getpass", side_effect=getpass.GetPassWarning("No secure terminal")):
            code, _, error = self.invoke(["--demo", "--role", "organizer"])
        self.assertEqual(code, 1)
        self.assertIn("Secure terminal input is unavailable", error)
        self.admin.create_user.assert_not_called()

    def test_password_file_permissions_empty_lines_and_invalid_utf8_are_rejected(self):
        path = self.private_file(secrets.token_urlsafe(16))
        path.chmod(0o644)
        with self.assertRaisesRegex(ValueError, "owner-only"):
            cli.read_password_file(path)
        path.chmod(0o600)
        for content in (b"", b" \n", b"first\nsecond", b"\xff"):
            with self.subTest(content=repr(content)):
                path.write_bytes(content)
                with self.assertRaises(ValueError):
                    cli.read_password_file(path)

    def test_symlink_password_file_is_rejected(self):
        source = self.private_file(secrets.token_urlsafe(16))
        link = self.root / "password-link"
        link.symlink_to(source)
        with self.assertRaises(OSError):
            cli.read_password_file(link)

    def test_saved_credentials_are_never_overwritten(self):
        identity = self.admin.create_user("organizer", ["organizer"])
        path = cli.save_identity(identity)
        before = path.read_bytes()
        with self.assertRaises(FileExistsError):
            cli.save_identity({**identity, "password": secrets.token_urlsafe(16)})
        self.assertEqual(path.read_bytes(), before)

    def test_failed_local_storage_reports_that_the_new_account_exists(self):
        with patch.object(cli, "save_identity", side_effect=PermissionError):
            code, _, error = self.invoke([])
        self.assertEqual(code, 1)
        self.assertIn("new account was created", error)

    def test_authentication_and_network_failures_hide_response_details(self):
        password = secrets.token_urlsafe(16)
        for failure in (HTTPError("http://keycloak.example.invalid/token", 401, "Unauthorized", {}, io.BytesIO(password.encode())),
                        URLError(password)):
            with self.subTest(error_type=type(failure).__name__):
                self.factory.side_effect = failure
                code, output, error = self.invoke([])
                self.assertEqual(code, 1)
                self.assertNotIn(password, output + error)


if __name__ == "__main__":
    unittest.main(verbosity=2)
