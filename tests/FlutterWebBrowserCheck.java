import java.net.URI;
import java.net.http.WebSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import tools.jackson.databind.JsonNode;

/** Real Flutter UI checks. Reuses the existing JDK/Chrome transport; no browser framework. */
public class FlutterWebBrowserCheck extends SwaggerUiBrowserCheck {
    static final List<String> PASSED = new ArrayList<>();
    static final String UI_TEXT = "Array.from(document.querySelectorAll('flt-semantics,input,textarea')).map(e=>[e.textContent,e.getAttribute('aria-label')||'',e.getAttribute('aria-valuetext')||'',e.value||''].join(' ')).join(' ')";
    static final String BUTTONS = "Array.from(document.querySelectorAll('[role=button],button'))";
    static String base;

    static class ApiCall {
        final String id;
        final String method;
        final boolean bearer;
        volatile int status;
        volatile String origin;
        ApiCall(String id, String method, boolean bearer) {
            this.id = id; this.method = method; this.bearer = bearer;
        }
    }

    static class TrackedPage extends Page {
        final StringBuilder tracking = new StringBuilder();
        final Map<String, ApiCall> byId = new ConcurrentHashMap<>();
        final List<ApiCall> api = new CopyOnWriteArrayList<>();
        final List<String> corsErrors = new CopyOnWriteArrayList<>();

        TrackedPage(String url) { super(url); }

        @Override
        public CompletableFuture<?> onText(WebSocket socket, CharSequence data, boolean last) {
            tracking.append(data);
            if (last) {
                JsonNode message = JSON.readTree(tracking.toString());
                tracking.setLength(0);
                JsonNode params = message.path("params");
                String id = params.path("requestId").asString("");
                String method = message.path("method").asString("");
                if (method.equals("Network.requestWillBeSent")) {
                    JsonNode request = params.path("request");
                    URI url = URI.create(request.path("url").asString());
                    String verb = request.path("method").asString();
                    if ("/api/v1/users/me".equals(url.getPath()) && List.of("GET", "PUT").contains(verb)) {
                        boolean bearer = false;
                        for (var entry : request.path("headers").properties()) {
                            if (entry.getKey().equalsIgnoreCase("authorization")) bearer = entry.getValue().asString().startsWith("Bearer ");
                        }
                        ApiCall call = new ApiCall(id, verb, bearer);
                        byId.put(id, call);
                        api.add(call);
                    }
                } else if (method.equals("Network.responseReceived") && byId.containsKey(id)) {
                    ApiCall call = byId.get(id);
                    JsonNode response = params.path("response");
                    call.status = response.path("status").asInt();
                    for (var entry : response.path("headers").properties()) {
                        if (entry.getKey().equalsIgnoreCase("access-control-allow-origin")) call.origin = entry.getValue().asString();
                    }
                } else if (method.equals("Network.loadingFailed") && byId.containsKey(id) && params.has("corsErrorStatus")) {
                    corsErrors.add("API CORS failure");
                }
            }
            return super.onText(socket, data, last);
        }

        void await(String label, String expression) throws Exception {
            for (int attempt = 0; attempt < 200; attempt++) {
                try { if (js(expression).asBoolean()) return; }
                catch (IllegalStateException transientNavigation) { /* A same-tab redirect replaces the JS context. */ }
                Thread.sleep(200);
            }
            fail(label);
        }

        void fail(String label) throws Exception {
            if (js("location.origin === " + JSON.writeValueAsString(base)).asBoolean()) {
                Path results = Path.of("tests/results");
                Files.createDirectories(results);
                JsonNode screenshot = call("Page.captureScreenshot", Map.of("format", "png"));
                Files.write(results.resolve("flutter-error.png"), Base64.getDecoder().decode(screenshot.path("data").asString()));
            }
            throw new IllegalStateException("Timed out: " + label);
        }

        void text(String text) throws Exception {
            for (int attempt = 0; attempt < 200; attempt++) {
                try {
                    if (js("(" + UI_TEXT + ").includes(" + JSON.writeValueAsString(text) + ")").asBoolean()) return;
                    // SelectableText can live inside a shadow root. Chrome's
                    // accessibility tree includes its actual screen-reader value.
                    JsonNode tree = call("Accessibility.getFullAXTree", Map.of());
                    for (JsonNode node : tree.path("nodes")) {
                        if (node.path("name").path("value").asString("").contains(text)
                                || node.path("value").path("value").asString("").contains(text)) return;
                    }
                } catch (IllegalStateException transientNavigation) { /* Reload replaces the accessibility tree. */ }
                Thread.sleep(200);
            }
            fail("visible text " + text);
        }

        void click(String label) throws Exception {
            String find = BUTTONS + ".find(e=>(e.getAttribute('aria-label')||e.textContent).trim()===" + JSON.writeValueAsString(label) + ")";
            await("button " + label, "!!(" + find + ")");
            js("(" + find + ").click();true");
        }
    }

    static void pass(String label) { PASSED.add(label); System.out.println("PASS " + label); }

    static void credentials(TrackedPage page, JsonNode identity, boolean wrongPassword) throws Exception {
        page.await("Keycloak credential form", "!!document.querySelector('#username') && !!document.querySelector('#password')");
        page.js("document.querySelector('#username').value=" + JSON.writeValueAsString(identity.path("username").asString())
                + ";document.querySelector('#password').value=" + JSON.writeValueAsString(wrongPassword ? "deliberately-incorrect-test-input" : identity.path("password").asString())
                + ";document.querySelector('#kc-login').click();true");
    }

    static String initializedProfile(TrackedPage page, JsonNode identity, int start) throws Exception {
        page.text("Profilul meu");
        page.text(identity.path("username").asString());
        page.text(identity.path("email").asString());
        page.text("participant");
        List<ApiCall> calls = page.api.subList(start, page.api.size());
        if (calls.size() != 2 || !calls.get(0).method.equals("PUT") || !calls.get(1).method.equals("GET"))
            throw new IllegalStateException("Expected exactly PUT followed by GET");
        String id = null;
        for (ApiCall call : calls) {
            if (call.status != 200 || !call.bearer || !base.equals(call.origin))
                throw new IllegalStateException("Expected HTTP 200, Bearer access token, and exact CORS origin");
            JsonNode result = page.call("Network.getResponseBody", Map.of("requestId", call.id));
            JsonNode body = JSON.readTree(result.path("body").asString());
            if (body.size() != 5 || !body.path("keycloakSubject").asString().equals(identity.path("id").asString()))
                throw new IllegalStateException("API profile does not match the Keycloak user");
            if (id != null && !id.equals(body.path("id").asString())) throw new IllegalStateException("PUT/GET profile IDs differ");
            id = body.path("id").asString();
        }
        return id;
    }

    public static void main(String[] args) throws Exception {
        JsonNode fixtures = JSON.readTree(Files.readString(Path.of(args[0])));
        JsonNode identity = fixtures.path("participant");
        base = System.getenv().getOrDefault("FLUTTER_WEB_TEST_URL", "http://localhost:8088").replaceAll("/$", "");
        String binary = System.getenv().getOrDefault("CHROME_BINARY", "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome");
        Path chromeProfile = Files.createTempDirectory("snapquest-flutter-chrome-");
        Process chrome = new ProcessBuilder(binary, "--headless=new", "--no-first-run", "--no-default-browser-check",
                "--remote-debugging-port=0", "--window-size=1440,1000", "--user-data-dir=" + chromeProfile)
                .redirectErrorStream(true).redirectOutput(chromeProfile.resolve("chrome.log").toFile()).start();
        try {
            Path portFile = chromeProfile.resolve("DevToolsActivePort");
            for (int i = 0; i < 100 && !Files.exists(portFile); i++) Thread.sleep(100);
            String devtools = "http://localhost:" + Files.readAllLines(portFile).getFirst();
            JsonNode target = request(devtools + "/json/new?about:blank", "PUT");
            try (TrackedPage page = new TrackedPage(target.path("webSocketDebuggerUrl").asString())) {
                page.call("Network.enable", Map.of());
                page.call("Accessibility.enable", Map.of());
                page.call("Page.navigate", Map.of("url", base + "/"));
                page.text("Bine ai venit în SnapQuest");
                if (!page.api.isEmpty()) throw new IllegalStateException("Anonymous page called the protected API");
                pass("Flutter login page served by Nginx; no anonymous API calls");
                page.click("Login");
                page.await("Keycloak login", "!!document.querySelector('#username')");
                String authUrl = page.js("location.href").asString();
                String authQuery = URI.create(authUrl).getRawQuery();
                if (!authQuery.contains("client_id=snapquest-web") || !authQuery.contains("response_type=code")
                        || !authQuery.contains("code_challenge_method=S256")) throw new IllegalStateException("Expected existing public client and Code + PKCE S256");
                pass("same-tab redirect uses snapquest-web and PKCE S256");
                credentials(page, identity, true);
                page.await("Keycloak rejects incorrect password", "document.body.innerText.toLowerCase().includes('invalid')");
                if (!page.api.isEmpty()) throw new IllegalStateException("Failed login called the profile API");
                pass("real Keycloak rejects incorrect password before any profile request");
                credentials(page, identity, false);
                String firstId = initializedProfile(page, identity, 0);
                pass("real login returns to Flutter; automatic PUT then GET display username, email and roles");
                Path results = Path.of("tests/results");
                Files.createDirectories(results);
                JsonNode screenshot = page.call("Page.captureScreenshot", Map.of("format", "png"));
                Files.write(results.resolve("flutter-profile.png"), Base64.getDecoder().decode(screenshot.path("data").asString()));
                int start = page.api.size();
                page.call("Page.reload", Map.of());
                Thread.sleep(1200);
                if (!firstId.equals(initializedProfile(page, identity, start))) throw new IllegalStateException("Profile changed after reload");
                pass("browser reload restores the session and reuses the same persistent profile");
                page.click("Logout");
                page.text("Bine ai venit în SnapQuest");
                pass("OIDC logout returns to the Flutter login page");
                start = page.api.size();
                page.click("Login");
                page.await("Keycloak requests credentials after logout", "!!document.querySelector('#password')");
                credentials(page, identity, false);
                if (!firstId.equals(initializedProfile(page, identity, start))) throw new IllegalStateException("Reauthentication duplicated the profile");
                pass("logout ends the Keycloak session; reauthentication reuses the profile ID");
                page.call("Network.setBlockedURLs", Map.of("urls", List.of("*://localhost:8081/api/v1/users/me")));
                page.call("Page.reload", Map.of());
                Thread.sleep(1200);
                page.text("Conexiunea sau autentificarea nu a putut fi finalizată.");
                pass("simulated API network failure has a readable error in Flutter");
                page.call("Network.setBlockedURLs", Map.of("urls", List.of()));
                start = page.api.size();
                page.click("Încearcă din nou");
                if (!firstId.equals(initializedProfile(page, identity, start))) throw new IllegalStateException("Retry changed the profile");
                pass("retry recovers the profile after the network is restored");
                page.click("Logout");
                page.text("Bine ai venit în SnapQuest");
                page.click("Login");
                page.await("authorization form for cancellation", "!!document.querySelector('#username')");
                String cancellation = page.js("(()=>{const u=new URL(location.href);const c=new URL(u.searchParams.get('redirect_uri'));c.searchParams.set('error','access_denied');c.searchParams.set('state',u.searchParams.get('state'));c.searchParams.set('iss',u.origin+'/realms/snapquest');return c.href})()").asString();
                page.call("Page.navigate", Map.of("url", cancellation));
                page.text("Conexiunea sau autentificarea nu a putut fi finalizată.");
                page.click("Încearcă din nou");
                page.text("Bine ai venit în SnapQuest");
                pass("OIDC error callback is sanitized and a fresh attempt is possible");
                start = page.api.size();
                page.click("Login");
                credentials(page, fixtures.path("withoutRole"), false);
                page.text("Contul nu are un rol SnapQuest acceptat.");
                if (page.api.size() != start + 1 || page.api.get(start).status != 403)
                    throw new IllegalStateException("Expected one denied PUT and no GET for a user without a role");
                page.click("Logout");
                page.text("Bine ai venit în SnapQuest");
                pass("real JWT without SnapQuest role displays 403; Logout remains functional");
                if (!page.corsErrors.isEmpty()) throw new IllegalStateException("Unexpected API CORS failures");
                pass("no API CORS errors during login, profile, errors or logout");
                Map<String, Object> report = new LinkedHashMap<>();
                report.put("passed", PASSED); report.put("count", PASSED.size());
                report.put("profileId", firstId); report.put("corsErrors", page.corsErrors.size());
                Files.writeString(results.resolve("flutter-browser.json"), JSON.writeValueAsString(report));
            }
        } finally {
            List<ProcessHandle> descendants = chrome.descendants().toList();
            chrome.destroy(); chrome.waitFor(10, TimeUnit.SECONDS);
            if (chrome.isAlive()) chrome.destroyForcibly().waitFor(10, TimeUnit.SECONDS);
            for (ProcessHandle child : descendants) {
                if (child.isAlive()) child.destroy();
            }
            for (int attempt = 0; Files.exists(chromeProfile); attempt++) {
                try (var files = Files.walk(chromeProfile)) {
                    for (Path path : files.sorted(java.util.Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
                } catch (java.nio.file.DirectoryNotEmptyException | java.nio.file.NoSuchFileException shutdownRace) {
                    if (attempt >= 9) throw shutdownRace;
                    Thread.sleep(250);
                }
            }
        }
    }
}
