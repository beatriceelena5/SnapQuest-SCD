"""Local Keycloak administration helpers. Credentials/tokens are never printed."""
import json
import os
import secrets
from pathlib import Path
from urllib.error import HTTPError
from urllib.parse import quote, urlencode
from urllib.request import Request, urlopen

ROOT = Path(__file__).resolve().parents[2]
REALM = "snapquest"
ROLES = ("participant", "organizer", "evaluator", "administrator")


class KeycloakRequestError(RuntimeError):
    """An HTTP failure without request credentials or a response body."""

    def __init__(self, method, path, status):
        self.status = status
        super().__init__(f"Keycloak {method} {path}: HTTP {status}")


class UserAlreadyExistsError(RuntimeError):
    """Existing identities must never be repurposed by account creation."""


class KeycloakAdmin:
    def __init__(self):
        self.base = os.getenv("KEYCLOAK_PUBLIC_URL", "http://localhost:8080").rstrip("/")
        self.realm_path = "/admin/realms/" + REALM
        self.authenticate()

    def authenticate(self):
        password_file = Path(os.getenv("KEYCLOAK_ADMIN_PASSWORD_FILE", str(ROOT / "infrastructure/.secrets/keycloak_admin_password")))
        form = urlencode({"grant_type": "password", "client_id": "admin-cli",
                          "username": os.getenv("KEYCLOAK_ADMIN_USER", "snapquest_admin"),
                          "password": password_file.read_text().strip()}).encode()
        with urlopen(Request(self.base + "/realms/master/protocol/openid-connect/token", data=form), timeout=15) as response:
            self.token = json.load(response)["access_token"]

    def request(self, method, path, body=None):
        data = json.dumps(body).encode() if body is not None else (b"" if method in ("POST", "PUT") else None)
        for attempt in range(2):
            request = Request(self.base + path, data=data, method=method,
                              headers={"Authorization": "Bearer " + self.token, "Content-Type": "application/json"})
            try:
                with urlopen(request, timeout=15) as response:
                    raw = response.read()
                    return (json.loads(raw) if raw else None), response.headers
            except HTTPError as error:
                if error.code == 401 and attempt == 0:
                    self.authenticate()
                    continue
                # Do not echo request headers, tokens, credentials or response bodies.
                raise KeycloakRequestError(method, path, error.code) from None

    def get(self, path):
        return self.request("GET", self.realm_path + path)[0]

    def client(self, client_id):
        matches = self.get("/clients?" + urlencode({"clientId": client_id}))
        return matches[0] if matches else None

    def audience_mapper(self, client):
        path = self.realm_path + "/clients/" + client["id"] + "/protocol-mappers/models"
        mappers = self.request("GET", path)[0]
        model = {"name": "snapquest-contest-audience", "protocol": "openid-connect",
                 "protocolMapper": "oidc-audience-mapper", "consentRequired": False,
                 "config": {"included.custom.audience": os.getenv("KEYCLOAK_API_AUDIENCE", "contest-service"),
                            "access.token.claim": "true", "id.token.claim": "false"}}
        existing = next((item for item in mappers if item["name"] == model["name"]), None)
        if existing:
            model["id"] = existing["id"]
            self.request("PUT", path + "/" + existing["id"], model)
        else:
            self.request("POST", path, model)

    def ensure_scopes(self, client):
        for scope in self.get("/client-scopes"):
            if scope["name"] in ("profile", "email", "roles", "web-origins", "basic"):
                self.request("PUT", self.realm_path + "/clients/" + client["id"]
                             + "/default-client-scopes/" + scope["id"])

    def create_public_client(self, client_id, callback, lifespan=None, audience=True):
        model = {"clientId": client_id, "protocol": "openid-connect", "enabled": True,
                 "publicClient": True, "standardFlowEnabled": True, "directAccessGrantsEnabled": False,
                 "implicitFlowEnabled": False, "serviceAccountsEnabled": False, "consentRequired": False,
                 "redirectUris": [callback], "webOrigins": [callback.split("/swagger-ui/")[0]],
                 "attributes": {"pkce.code.challenge.method": "S256"}}
        if lifespan is not None:
            model["attributes"]["access.token.lifespan"] = str(lifespan)
        self.request("POST", self.realm_path + "/clients", model)
        client = self.client(client_id)
        self.ensure_scopes(client)
        if audience:
            self.audience_mapper(client)
        return client

    def user_exists(self, username):
        return bool(self.get("/users?" + urlencode({"username": username, "exact": "true"})))

    def create_user(self, username, roles, email=None, *, password=None):
        # Preserve random credentials for existing callers and automated tests.
        roles = list(roles)
        if not set(roles) <= set(ROLES):
            raise ValueError("Only the existing SnapQuest roles are accepted.")
        if password is not None and (not isinstance(password, str) or not password.strip()):
            raise ValueError("The supplied password must not be empty.")
        if self.user_exists(username):
            raise UserAlreadyExistsError(
                f"Username '{username}' already exists; its password and roles were not changed.")
        password = secrets.token_urlsafe(24) if password is None else password
        model = {"username": username, "enabled": True, "emailVerified": True,
                 "email": email or username + "@example.invalid", "firstName": "SnapQuest", "lastName": "Demo",
                 "requiredActions": [], "credentials": [{"type": "password", "value": password, "temporary": False}]}
        try:
            _, headers = self.request("POST", self.realm_path + "/users", model)
        except KeycloakRequestError as error:
            if error.status == 409:
                # Another creator may win after the exact-username lookup.
                raise UserAlreadyExistsError(
                    f"Keycloak reported an existing username or email for '{username}'; "
                    "no existing password or roles were changed.") from None
            raise
        user_id = headers["Location"].rstrip("/").split("/")[-1]
        try:
            self.set_roles(user_id, roles)
        except (RuntimeError, OSError, ValueError):
            raise RuntimeError(
                f"User '{username}' was created, but its roles could not be assigned. "
                "Review this new account in Keycloak before retrying; no existing account was changed.") from None
        return {"id": user_id, "username": username, "password": password, "email": model["email"], "roles": list(roles)}

    def set_roles(self, user_id, roles):
        if not set(roles) <= set(ROLES):
            raise ValueError("Only the existing SnapQuest roles are accepted.")
        path = self.realm_path + "/users/" + quote(user_id, safe="") + "/role-mappings/realm"
        assigned = self.request("GET", path)[0]
        current_app_roles = [item for item in assigned if item["name"] in ROLES]
        if current_app_roles:
            self.request("DELETE", path, current_app_roles)
        requested = [self.get("/roles/" + quote(role, safe="")) for role in roles]
        if requested:
            self.request("POST", path, requested)


def reconcile(admin):
    # Deliberately never PUT the realm: registrationAllowed and realm policies stay intact.
    before = admin.get("")["registrationAllowed"]
    callback = os.getenv("CONTEST_PUBLIC_URL", "http://localhost:8081").rstrip("/") + "/swagger-ui/oauth2-redirect.html"
    swagger = admin.client("snapquest-swagger")
    if swagger is None:
        swagger = admin.create_public_client("snapquest-swagger", callback)
    else:
        swagger.update({"publicClient": True, "standardFlowEnabled": True, "implicitFlowEnabled": False,
                        "directAccessGrantsEnabled": False, "serviceAccountsEnabled": False,
                        "redirectUris": [callback], "webOrigins": [callback.split("/swagger-ui/")[0]]})
        swagger.setdefault("attributes", {})["pkce.code.challenge.method"] = "S256"
        admin.request("PUT", admin.realm_path + "/clients/" + swagger["id"], swagger)
    web = admin.client("snapquest-web")
    if web is None:
        raise RuntimeError("Expected Keycloak client missing: snapquest-web")
    origins = list(dict.fromkeys(os.getenv(name, default).rstrip("/") for name, default in (
        ("FRONTEND_PUBLIC_URL", "http://localhost:8088"), ("FRONTEND_DEV_URL", "http://localhost:5173"))))
    callbacks = [origin + "/auth/callback.html" for origin in origins]
    web.update({"publicClient": True, "standardFlowEnabled": True, "implicitFlowEnabled": False,
                "directAccessGrantsEnabled": False, "serviceAccountsEnabled": False,
                "redirectUris": callbacks, "webOrigins": origins})
    web.setdefault("attributes", {}).update({"pkce.code.challenge.method": "S256",
                                             "post.logout.redirect.uris": "##".join(callbacks)})
    admin.request("PUT", admin.realm_path + "/clients/" + web["id"], web)
    for name in ("snapquest-web", "snapquest-swagger"):
        client = admin.client(name)
        if client is None:
            raise RuntimeError("Expected Keycloak client missing: " + name)
        admin.ensure_scopes(client)
        admin.audience_mapper(client)
    assert set(ROLES) <= {role["name"] for role in admin.get("/roles")}
    assert admin.get("")["registrationAllowed"] == before
    print("PASS existing realm reconciled: public web/Swagger clients, PKCE, redirects/logout, API audience; registration policy preserved")


if __name__ == "__main__":
    reconcile(KeycloakAdmin())
