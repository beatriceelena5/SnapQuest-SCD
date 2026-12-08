#!/usr/bin/env python3
"""Offline prerequisite regressions; no Docker, Keycloak or database writes."""
import contextlib
import copy
import io
import json
from pathlib import Path
import subprocess
import tempfile
import unittest
from unittest.mock import Mock, patch

import keycloak_profile_e2e as e2e


class E2EPrerequisiteTests(unittest.TestCase):
    def setUp(self):
        self.stack = contextlib.ExitStack()
        self.addCleanup(self.stack.close)
        self.root = Path(self.stack.enter_context(tempfile.TemporaryDirectory(prefix="snapquest-prerequisite-test-")))
        self.password = self.root / "admin-password"
        self.password.write_text("offline fixture; never sent to an identity provider")
        self.modern = True
        self.javascript = b"Search contests... Clear Search Select date and time"
        self.issuer = "http://keycloak.example.invalid/realms/snapquest"
        for name, value in {"__file__": str(self.root / "helper.py"), "STACK": "isolated-stack",
                            "BASE": "http://contest.example.invalid", "IDP": "http://keycloak.example.invalid",
                            "CALLBACK": "http://contest.example.invalid/swagger-ui/oauth2-redirect.html"}.items():
            self.stack.enter_context(patch.object(e2e, name, value))
        names = "\n".join("isolated-stack_" + name for name in ("postgres", "keycloak", "contest-service", "frontend"))
        self.docker = self.mock(e2e.subprocess, "run", return_value=subprocess.CompletedProcess([], 0, stdout=names, stderr=""))
        self.containers = self.mock(e2e.subprocess, "check_output", return_value="fixture-postgres\n")
        self.http = self.mock(e2e, "urlopen", side_effect=self.response)
        self.admin_constructor = self.mock(e2e, "KeycloakAdmin")
        self.stack.enter_context(patch.dict(e2e.os.environ, {
            "KEYCLOAK_ADMIN_PASSWORD_FILE": str(self.password), "FLUTTER_WEB_TEST_URL": "http://frontend.example.invalid",
            "KEYCLOAK_API_AUDIENCE": "contest-service"}))
        self.output = io.StringIO()
        self.stack.enter_context(contextlib.redirect_stdout(self.output))
        self.stack.enter_context(contextlib.redirect_stderr(self.output))

    def mock(self, owner, name, **options):
        return self.stack.enter_context(patch.object(owner, name, **options))

    def response(self, request, **_):
        url = request.full_url if hasattr(request, "full_url") else request
        if url.endswith("/actuator/health/readiness"):
            body = {"status": "UP"}
        elif url.endswith("/.well-known/openid-configuration"):
            body = {"issuer": self.issuer}
        elif url.endswith("/manifest.json"):
            body = {"name": "SnapQuest" if self.modern else "snapquest", "theme_color": "#612940" if self.modern else "#0175C2"}
        elif url.endswith("/main.dart.js"):
            return io.BytesIO(self.javascript)
        else:
            result = io.BytesIO(b"")
            result.status = 200
            return result
        return io.BytesIO(json.dumps(body).encode())

    def blocked(self, **options):
        with self.assertRaises(SystemExit) as failure:
            e2e.require_runtime("probe", **options)
        self.assertEqual(failure.exception.code, 2)
        report = json.loads((self.root / "results/probe.json").read_text())
        self.assertEqual(report["status"], "NOT RUN")
        self.assertEqual(report["count"], 0)
        self.admin_constructor.assert_not_called()
        return report

    def test_missing_stack_replaces_stale_pass_without_authentication(self):
        (self.root / "results").mkdir()
        (self.root / "results/probe.json").write_text('{"status":"PASS","count":99}')
        self.docker.return_value.stdout = ""
        self.assertIn("required services", self.blocked(browser=True)["reason"])
        self.http.assert_not_called()
        self.containers.assert_not_called()

    def test_wrong_public_issuer_blocks_before_fixture_creation(self):
        self.issuer = "http://wrong.example.invalid/realms/snapquest"
        self.assertIn("issuer", self.blocked()["reason"])

    def test_legacy_frontend_is_not_accepted_as_a_browser_pass(self):
        self.modern = False
        self.assertIn("modernized", self.blocked(browser=True)["reason"])
        self.modern = True
        self.javascript = b"stale JavaScript behind modern metadata"
        self.assertIn("modernized", self.blocked(browser=True)["reason"])

    def test_modern_prerequisites_do_not_authenticate_or_report_pass(self):
        e2e.require_runtime("probe", browser=True)
        self.admin_constructor.assert_not_called()
        self.assertFalse((self.root / "results/probe.json").exists())
        self.docker.assert_called_once()
        self.assertEqual(self.docker.call_args.args[0][:3], ["docker", "stack", "services"])

    def test_missing_admin_file_blocks_without_creating_credentials(self):
        self.password.unlink()
        self.assertIn("KEYCLOAK_ADMIN_PASSWORD_FILE", self.blocked(browser=True)["reason"])
        self.assertFalse(self.password.exists())

    def configuration(self):
        admin = Mock()
        admin.realm_path = "/admin/realms/snapquest"
        clients = {}
        for name, callback in {"snapquest-swagger": e2e.CALLBACK, "snapquest-web": "http://frontend.example.invalid/auth/callback.html"}.items():
            clients[name] = {"id": name, "enabled": True, "publicClient": True, "standardFlowEnabled": True,
                             "directAccessGrantsEnabled": False, "implicitFlowEnabled": False,
                             "redirectUris": [callback], "webOrigins": ["http://contest.example.invalid" if name.endswith("swagger") else "http://frontend.example.invalid"],
                             "defaultClientScopes": ["profile", "email", "roles"],
                             "attributes": {"pkce.code.challenge.method": "S256", "post.logout.redirect.uris": callback}}
        admin.client.side_effect = clients.get
        admin.get.side_effect = lambda path: {"registrationAllowed": False} if not path else [{"name": role} for role in e2e.ROLES]
        admin.request.return_value = ([{"protocolMapper": "oidc-audience-mapper", "config": {"included.custom.audience": "contest-service", "access.token.claim": "true"}}], {})
        return admin, clients

    def test_keycloak_configuration_check_is_read_only(self):
        admin, clients = self.configuration()
        before = copy.deepcopy(clients)
        e2e.check_keycloak_configuration(admin, browser=True)
        self.assertEqual(clients, before)
        self.assertTrue(admin.request.called)
        self.assertTrue(all(call.args[0] == "GET" for call in admin.request.call_args_list))
        admin.create_user.assert_not_called()

    def test_missing_audience_fails_without_reconciling_clients(self):
        admin, _ = self.configuration()
        admin.request.return_value = ([], {})
        with self.assertRaisesRegex(AssertionError, "audience mapper"):
            e2e.check_keycloak_configuration(admin, browser=True)
        self.assertTrue(all(call.args[0] == "GET" for call in admin.request.call_args_list))

    def test_restart_waits_for_a_different_container_before_readiness(self):
        self.containers.side_effect = ["old-task", "old-task", "replacement-task"]
        ready = self.mock(e2e, "wait_ready", side_effect=lambda: self.assertEqual(self.containers.call_count, 3))
        self.mock(e2e.time, "sleep")
        e2e.restart_contest_service()
        ready.assert_called_once_with()
        self.docker.assert_called_once_with(["docker", "service", "update", "--force", "--detach=true", "isolated-stack_contest-service"],
                                           check=True, stdout=subprocess.DEVNULL)


if __name__ == "__main__":
    unittest.main(verbosity=2)
