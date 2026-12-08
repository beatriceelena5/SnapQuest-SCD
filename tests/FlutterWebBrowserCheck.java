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
    static final String CONTENT_TEXT = "Array.from(document.querySelectorAll('flt-semantics')).map(e=>[e.textContent,e.getAttribute('aria-label')||''].join(' ')).join(' ')";
    static final String BUTTONS = "Array.from(document.querySelectorAll('[role=button],button,[role=menuitem]'))";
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
                        for (Map.Entry<String, JsonNode> entry : request.path("headers").properties()) {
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
                    for (Map.Entry<String, JsonNode> entry : response.path("headers").properties()) {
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

        void content(String expected) throws Exception {
            // Typed search text is not evidence that a result/detail rendered.
            await("rendered content " + expected, "(" + CONTENT_TEXT + ").includes(" + JSON.writeValueAsString(expected) + ")");
        }

        String action(String label) {
            return BUTTONS + ".find(e=>(e.getAttribute('aria-label')||e.textContent).trim()===" + JSON.writeValueAsString(label) + ")";
        }

        String field(String label) {
            if (label.equals("Search contests...")) {
                // The hint disappears from the accessible name after typing.
                // Anchor the persistent search to the header's named logo.
                return "(()=>{const named=Array.from(document.querySelectorAll('input')).find(e=>(e.getAttribute('aria-label')||'').includes('Search contests...'));if(named)return named;const logo=document.querySelector('[aria-label=\"SnapQuest Home\"]');for(let parent=logo?.parentElement;parent;parent=parent.parentElement){const input=parent.querySelector('input:not([type=hidden])');if(input)return input}return null})()";
            }
            return "Array.from(document.querySelectorAll('input,textarea,[role=textbox]')).find(e=>(e.getAttribute('aria-label')||'').includes("
                    + JSON.writeValueAsString(label) + "))";
        }

        void click(String label) throws Exception {
            String find = action(label);
            await("action " + label, "!!(" + find + ")");
            tap(find);
        }

        void clickPrefix(String label) throws Exception {
            String find = BUTTONS + ".find(e=>(e.getAttribute('aria-label')||e.textContent).trim().startsWith(" + JSON.writeValueAsString(label) + "))";
            await("action starting with " + label, "!!(" + find + ")");
            tap(find);
        }

        void tap(String find) throws Exception {
            JsonNode box = js("(async()=>{let previous=null,stable=0;for(let i=0;i<120;i++){const e=(" + find + ");if(!e||!e.isConnected){stable=0;await new Promise(requestAnimationFrame);continue}const r=e.getBoundingClientRect();if(r.width<=0||r.height<=0){stable=0;await new Promise(requestAnimationFrame);continue}if(previous&&Math.abs(r.x-previous.x)<0.25&&Math.abs(r.y-previous.y)<0.25&&Math.abs(r.width-previous.width)<0.25&&Math.abs(r.height-previous.height)<0.25)stable++;else stable=0;if(stable>=2)return {x:r.x+r.width/2,y:r.y+r.height/2,width:r.width,height:r.height,viewportWidth:innerWidth,viewportHeight:innerHeight};previous={x:r.x,y:r.y,width:r.width,height:r.height};await new Promise(requestAnimationFrame)}throw Error('Control did not settle')})()");
            if (box.path("width").asDouble() <= 0 || box.path("height").asDouble() <= 0
                    || box.path("x").asDouble() < 0 || box.path("x").asDouble() >= box.path("viewportWidth").asDouble()
                    || box.path("y").asDouble() < 0 || box.path("y").asDouble() >= box.path("viewportHeight").asDouble()) {
                throw new IllegalStateException("Accessible action is outside the viewport: " + box);
            }
            for (String type : List.of("mousePressed", "mouseReleased")) {
                call("Input.dispatchMouseEvent", Map.of("x", box.path("x").asDouble(), "y", box.path("y").asDouble(),
                        "button", "left", "clickCount", 1, "type", type));
            }
        }

        void header() throws Exception {
            await("single persistent header and visible search", "(()=>{const logos=document.querySelectorAll('[aria-label=\"SnapQuest Home\"]');const search=("
                    + field("Search contests...") + ");if(logos.length!==1||!search)return false;const r=search.getBoundingClientRect();return r.width>0&&r.left>=0&&r.right<=innerWidth&&r.top>=0&&r.bottom<=innerHeight})()");
        }

        void navigate(String label) throws Exception {
            header();
            if (!js("!!(" + action(label) + ")").asBoolean()) click("Navigation");
            click(label);
            header();
        }

        void noCreate() throws Exception {
            header();
            boolean compact = js("!!(" + action("Navigation") + ")").asBoolean();
            if (compact) {
                click("Navigation");
                await("navigation menu opened", "!!document.querySelector('[role=menu]')");
            }
            if (js("!!(" + action("Create Contest") + ")").asBoolean()) {
                throw new IllegalStateException("Create Contest is exposed without the organizer role");
            }
            if (compact) {
                call("Input.dispatchKeyEvent", Map.of("type", "keyDown", "key", "Escape", "code", "Escape", "windowsVirtualKeyCode", 27, "nativeVirtualKeyCode", 27));
                call("Input.dispatchKeyEvent", Map.of("type", "keyUp", "key", "Escape", "code", "Escape", "windowsVirtualKeyCode", 27, "nativeVirtualKeyCode", 27));
                await("navigation menu dismissed", "!document.querySelector('[role=menu],[role=menuitem]')");
                header();
            }
        }

        void focusField(String label) throws Exception {
            String find = field(label);
            await("field " + label, "!!(" + find + ")");
            tap(find);
            await("focused field " + label, "(()=>{let e=document.activeElement;while(e?.shadowRoot?.activeElement)e=e.shadowRoot.activeElement;return e===(" + field(label) + ")})()");
            // Focus reaches the DOM before Flutter attaches its input channel.
            js("new Promise(resolve=>requestAnimationFrame(()=>requestAnimationFrame(resolve)))");
        }

        String fieldValue(String label) throws Exception {
            // Flutter populates the native value when the field is focused.
            focusField(label);
            return js("(" + field(label) + ").value").asString();
        }

        void fill(String label, String value) throws Exception {
            focusField(label);
            if (js("(" + field(label) + ").readOnly").asBoolean()) {
                throw new IllegalStateException("Use the date/time picker for read-only fields");
            }
            int modifier = System.getProperty("os.name").startsWith("Mac") ? 4 : 2;
            call("Input.dispatchKeyEvent", Map.of("type", "rawKeyDown", "key", "a", "code", "KeyA", "modifiers", modifier, "commands", List.of("selectAll")));
            call("Input.dispatchKeyEvent", Map.of("type", "keyUp", "key", "a", "code", "KeyA"));
            call("Input.insertText", Map.of("text", value));
            await("updated field " + label, "(" + field(label) + ")?.value===" + JSON.writeValueAsString(value));
        }

        void search(String query) throws Exception {
            fill("Search contests...", query);
            await("search query entered", "(" + field("Search contests...") + ")?.value===" + JSON.writeValueAsString(query));
            call("Input.dispatchKeyEvent", Map.of("type", "keyDown", "key", "Enter", "code", "Enter", "windowsVirtualKeyCode", 13, "nativeVirtualKeyCode", 13));
            call("Input.dispatchKeyEvent", Map.of("type", "keyUp", "key", "Enter", "code", "Enter", "windowsVirtualKeyCode", 13, "nativeVirtualKeyCode", 13));
            header();
        }

        void clearSearch() throws Exception {
            click("Clear Search");
            if (!fieldValue("Search contests...").isEmpty()) {
                throw new IllegalStateException("Search was not cleared");
            }
            header();
        }

        void listLoaded() throws Exception {
            text("Explore photography contests.");
            await("public contest list", "(" + UI_TEXT + ").includes('No contests found') || "
                    + BUTTONS + ".some(e=>(e.getAttribute('aria-label')||e.textContent).startsWith('View details for '))");
            header();
        }

        void profileCalls(int start, int count) throws Exception {
            for (int attempt = 0; attempt < 200; attempt++) {
                if (api.size() >= start + count && api.subList(start, start + count).stream().allMatch(item -> item.status != 0)) return;
                Thread.sleep(100);
            }
            fail("completed profile API calls");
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
        page.profileCalls(start, 2);
        page.text("My Profile");
        page.text(identity.path("username").asString());
        page.text(identity.path("email").asString());
        for (JsonNode role : identity.path("roles")) page.text(role.asString());
        page.header();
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
            if (!body.path("username").asString().equals(identity.path("username").asString())
                    || !body.path("email").asString().equals(identity.path("email").asString())
                    || !body.path("roles").equals(identity.path("roles")))
                throw new IllegalStateException("API profile metadata or current roles differ from the authenticated identity");
            if (id != null && !id.equals(body.path("id").asString())) throw new IllegalStateException("PUT/GET profile IDs differ");
            id = body.path("id").asString();
        }
        return id;
    }

    public static void main(String[] args) throws Exception {
        PASSED.clear();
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
                page.text("Welcome to SnapQuest");
                if (!page.api.isEmpty()) throw new IllegalStateException("Anonymous page called the protected API");
                page.header();
                page.noCreate();
                pass("modernized English login screen has one persistent header and no anonymous protected API calls");
                page.navigate("Contests");
                page.listLoaded();
                page.search("sq-no-match-" + java.util.UUID.randomUUID());
                page.text("No contests found");
                page.clearSearch();
                page.listLoaded();
                pass("anonymous public search, no-results state and clear work with the persistent header");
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
                page.noCreate();
                int afterLogin = page.api.size();
                page.navigate("Contests"); page.listLoaded(); page.noCreate();
                page.navigate("My Profile"); page.text(identity.path("username").asString());
                if (page.api.size() != afterLogin) throw new IllegalStateException("Navigation unexpectedly reinitialized the profile");
                pass("real login returns to Flutter; automatic PUT then GET display username, email and roles");
                pass("participant navigates through Contests and My Profile without organizer controls or duplicate initialization");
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
                page.text("Welcome to SnapQuest");
                pass("OIDC logout returns to the Flutter login page");
                start = page.api.size();
                page.click("Login");
                page.await("Keycloak requests credentials after logout", "!!document.querySelector('#password')");
                credentials(page, identity, false);
                if (!firstId.equals(initializedProfile(page, identity, start))) throw new IllegalStateException("Reauthentication duplicated the profile");
                pass("logout ends the Keycloak session; reauthentication reuses the profile ID");
                String apiBase = System.getenv().getOrDefault("CONTEST_PUBLIC_URL", "http://localhost:8081").replaceAll("/$", "");
                page.call("Network.setBlockedURLs", Map.of("urls", List.of(apiBase + "/api/v1/users/me")));
                page.call("Page.reload", Map.of());
                Thread.sleep(1200);
                page.text("Connection or authentication failed.");
                pass("simulated API network failure has a readable error in Flutter");
                page.call("Network.setBlockedURLs", Map.of("urls", List.of()));
                start = page.api.size();
                page.click("Try Again");
                if (!firstId.equals(initializedProfile(page, identity, start))) throw new IllegalStateException("Retry changed the profile");
                pass("retry recovers the profile after the network is restored");
                page.click("Logout");
                page.text("Welcome to SnapQuest");
                page.click("Login");
                page.await("authorization form for cancellation", "!!document.querySelector('#username')");
                String cancellation = page.js("(()=>{const u=new URL(location.href);const c=new URL(u.searchParams.get('redirect_uri'));c.searchParams.set('error','access_denied');c.searchParams.set('state',u.searchParams.get('state'));c.searchParams.set('iss',u.origin+'/realms/snapquest');return c.href})()").asString();
                page.call("Page.navigate", Map.of("url", cancellation));
                page.text("Connection or authentication failed.");
                page.click("Try Again");
                page.text("Welcome to SnapQuest");
                pass("OIDC error callback is sanitized and a fresh attempt is possible");
                start = page.api.size();
                page.click("Login");
                credentials(page, fixtures.path("withoutRole"), false);
                page.text("Your account does not have an accepted SnapQuest role.");
                page.profileCalls(start, 1);
                page.noCreate();
                if (page.api.size() != start + 1 || page.api.get(start).status != 403 || !base.equals(page.api.get(start).origin))
                    throw new IllegalStateException("Expected one denied PUT and no GET for a user without a role");
                page.click("Logout");
                page.text("Welcome to SnapQuest");
                pass("real JWT without SnapQuest role displays 403; Logout remains functional");
                if (!page.corsErrors.isEmpty()) throw new IllegalStateException("Unexpected API CORS failures");
                pass("no API CORS errors during login, profile, errors or logout");
                Map<String, Object> report = new LinkedHashMap<>();
                report.put("status", "PASS");
                report.put("frontendModernized", true); report.put("frontendUrl", base);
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
                try (java.util.stream.Stream<Path> files = Files.walk(chromeProfile)) {
                    for (Path path : files.sorted(java.util.Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
                } catch (java.nio.file.DirectoryNotEmptyException | java.nio.file.NoSuchFileException shutdownRace) {
                    if (attempt >= 9) throw shutdownRace;
                    Thread.sleep(250);
                }
            }
        }
    }
}
