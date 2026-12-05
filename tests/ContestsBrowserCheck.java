import java.net.URI;
import java.net.http.WebSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import tools.jackson.databind.JsonNode;

/** Real Flutter form -> Keycloak access token -> API -> PostgreSQL, in Chrome. */
public class ContestsBrowserCheck extends FlutterWebBrowserCheck {
    static class ContestCall {
        String id, path, method, origin;
        boolean bearer;
        JsonNode submitted;
        volatile int status;
    }

    static class ContestPage extends TrackedPage {
        final StringBuilder events = new StringBuilder();
        final Map<String, ContestCall> contestsById = new ConcurrentHashMap<>();
        final List<ContestCall> contests = new CopyOnWriteArrayList<>();

        ContestPage(String url) { super(url); }

        @Override
        public CompletableFuture<?> onText(WebSocket socket, CharSequence data, boolean last) {
            events.append(data);
            if (last) {
                JsonNode event = JSON.readTree(events.toString());
                events.setLength(0);
                JsonNode params = event.path("params");
                String method = event.path("method").asString("");
                String id = params.path("requestId").asString("");
                if (method.equals("Network.requestWillBeSent")) {
                    JsonNode request = params.path("request");
                    URI url = URI.create(request.path("url").asString());
                    String verb = request.path("method").asString();
                    if (url.getPath() != null && url.getPath().startsWith("/api/v1/contests") && List.of("GET", "POST").contains(verb)) {
                        ContestCall call = new ContestCall();
                        call.id = id; call.method = verb; call.path = url.getPath();
                        for (var entry : request.path("headers").properties()) {
                            if (entry.getKey().equalsIgnoreCase("authorization")) call.bearer = entry.getValue().asString().startsWith("Bearer ");
                        }
                        if (verb.equals("POST")) call.submitted = JSON.readTree(request.path("postData").asString());
                        contestsById.put(id, call); contests.add(call);
                    }
                } else if (method.equals("Network.responseReceived") && contestsById.containsKey(id)) {
                    ContestCall call = contestsById.get(id);
                    JsonNode response = params.path("response");
                    call.status = response.path("status").asInt();
                    for (var entry : response.path("headers").properties()) {
                        if (entry.getKey().equalsIgnoreCase("access-control-allow-origin")) call.origin = entry.getValue().asString();
                    }
                } else if (method.equals("Network.loadingFailed") && contestsById.containsKey(id) && params.has("corsErrorStatus")) {
                    corsErrors.add("Contest API CORS failure");
                }
            }
            return super.onText(socket, data, last);
        }

        void fill(String label, String value) throws Exception {
            String find = "Array.from(document.querySelectorAll('input,textarea,[role=textbox]')).find(e=>(e.getAttribute('aria-label')||'').includes(" + JSON.writeValueAsString(label) + "))";
            await("form field " + label, "!!(" + find + ")");
            // A real pointer gesture focuses Flutter's editing client. Calling
            // click() on its semantics input alone does not edit the TextField.
            JsonNode box = js("(()=>{const r=(" + find + ").getBoundingClientRect();return {x:r.x+r.width/2,y:r.y+r.height/2}})()");
            Map<String, Object> position = Map.of("x", box.path("x").asDouble(), "y", box.path("y").asDouble(),
                    "button", "left", "clickCount", 1, "type", "mousePressed");
            call("Input.dispatchMouseEvent", position);
            call("Input.dispatchMouseEvent", Map.of("x", box.path("x").asDouble(), "y", box.path("y").asDouble(),
                    "button", "left", "clickCount", 1, "type", "mouseReleased"));
            Thread.sleep(100);
            call("Input.insertText", Map.of("text", value));
            Thread.sleep(100);
        }

        void chooseFalse() throws Exception {
            String find = "Array.from(document.querySelectorAll('flt-semantics,[role=button],[role=combobox]')).find(e=>(e.getAttribute('aria-label')||e.textContent).trim()==='Votul participanților')";
            await("required voting choice", "!!(" + find + ")");
            js("(" + find + ").click();true");
            String item = "Array.from(document.querySelectorAll('flt-semantics,[role=option],[role=button]')).find(e=>(e.getAttribute('aria-label')||e.textContent).trim()==='Nepermis')";
            await("explicit false option", "!!(" + item + ")");
            js("(" + item + ").click();true");
        }

        String profile(JsonNode identity, int start) throws Exception {
            text("Profilul meu"); text(identity.path("username").asString());
            text(identity.path("roles").get(0).asString());
            List<ApiCall> calls = api.subList(start, api.size());
            if (calls.size() != 2 || !calls.get(0).method.equals("PUT") || !calls.get(1).method.equals("GET"))
                throw new IllegalStateException("Expected automatic PUT then GET after login");
            JsonNode result = call("Network.getResponseBody", Map.of("requestId", calls.get(1).id));
            JsonNode body = JSON.readTree(result.path("body").asString());
            if (!body.path("keycloakSubject").asString().equals(identity.path("id").asString()))
                throw new IllegalStateException("Wrong authenticated profile");
            return body.path("id").asString();
        }

        void home() throws Exception {
            call("Page.navigate", Map.of("url", base + "/"));
            text("Profilul meu");
        }

        void noCreate() throws Exception {
            if (js(BUTTONS + ".some(e=>(e.getAttribute('aria-label')||e.textContent).includes('Creează concurs'))").asBoolean())
                throw new IllegalStateException("Create button visible without organizer role");
        }
    }

    static void restartService() throws Exception {
        String stack = System.getenv().getOrDefault("STACK_NAME", "snapquest-setup-check");
        Process update = new ProcessBuilder("docker", "service", "update", "--force", "--detach=true", stack + "_contest-service")
                .redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD).start();
        if (update.waitFor() != 0) throw new IllegalStateException("Swarm restart failed");
        Thread.sleep(5000);
        String api = System.getenv().getOrDefault("CONTEST_PUBLIC_URL", "http://localhost:8081");
        for (int attempt = 0; attempt < 90; attempt++) {
            try {
                if (request(api + "/actuator/health/readiness", "GET").path("status").asString().equals("UP")) return;
            } catch (Exception notReady) { /* Replacement task starts against the same persistent DB. */ }
            Thread.sleep(1000);
        }
        throw new IllegalStateException("Contest Service did not recover");
    }

    public static void main(String[] args) throws Exception {
        JsonNode fixtures = JSON.readTree(Files.readString(Path.of(args[0])));
        JsonNode organizer = fixtures.path("organizer");
        base = System.getenv().getOrDefault("FLUTTER_WEB_TEST_URL", "http://localhost:8088").replaceAll("/$", "");
        String binary = System.getenv().getOrDefault("CHROME_BINARY", "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome");
        Path chromeProfile = Files.createTempDirectory("snapquest-contests-chrome-");
        Process chrome = new ProcessBuilder(binary, "--headless=new", "--no-first-run", "--no-default-browser-check",
                "--remote-debugging-port=0", "--window-size=1440,1800", "--user-data-dir=" + chromeProfile)
                .redirectErrorStream(true).redirectOutput(chromeProfile.resolve("chrome.log").toFile()).start();
        try {
            Path portFile = chromeProfile.resolve("DevToolsActivePort");
            for (int i = 0; i < 100 && !Files.exists(portFile); i++) Thread.sleep(100);
            String devtools = "http://localhost:" + Files.readAllLines(portFile).getFirst();
            JsonNode target = request(devtools + "/json/new?about:blank", "PUT");
            try (ContestPage page = new ContestPage(target.path("webSocketDebuggerUrl").asString())) {
                page.call("Network.enable", Map.of()); page.call("Accessibility.enable", Map.of());
                page.call("Emulation.setTimezoneOverride", Map.of("timezoneId", "Europe/Bucharest"));
                page.call("Page.navigate", Map.of("url", base + "/"));
                page.text("Bine ai venit în SnapQuest"); page.noCreate();
                page.click("Concursuri"); page.text("Concursuri");
                page.await("anonymous list contents", "(" + UI_TEXT + ").includes('Nu există concursuri încă.') || "
                        + BUTTONS + ".some(e=>(e.getAttribute('aria-label')||e.textContent).startsWith('Detalii concurs '))");
                if (page.contests.isEmpty() || page.contests.getFirst().bearer || page.contests.getFirst().status != 200)
                    throw new IllegalStateException("Expected completed public list GET without bearer");
                page.noCreate();
                pass("anonymous Flutter loads the public list without a token and hides create");
                page.call("Page.navigate", Map.of("url", base + "/"));
                page.text("Bine ai venit în SnapQuest"); page.click("Login");
                credentials(page, organizer, false);
                String profileId = page.profile(organizer, 0);
                pass("organizer Code+PKCE login automatically initializes and reads the real profile");
                page.click("Creează concurs"); page.text("Tema și regulamentul descriptiv");
                page.click("Salvează concursul"); page.text("Completează titlul."); page.text("Alege explicit o opțiune.");
                if (page.contests.stream().anyMatch(c -> c.method.equals("POST"))) throw new IllegalStateException("Invalid form submitted");
                pass("empty form requires all fields and an explicit Boolean, without a POST");
                String title = fixtures.path("title").asString();
                page.fill("Titlu", title);
                page.fill("Descriere", "Tema și regulamentul din testul real Flutter.");
                page.fill("Început înscrieri", "2020-01-01 10:00");
                page.fill("Sfârșit înscrieri", "2020-01-10 10:00");
                page.fill("Început jurizare", "2020-01-02 10:00");
                page.fill("Sfârșit jurizare", "2020-01-03 10:00");
                page.fill("Limită voturi publice", "2"); page.chooseFalse();
                page.click("Salvează concursul"); page.text("Concurs creat și salvat."); page.text(title);
                List<ContestCall> posts = page.contests.stream().filter(c -> c.method.equals("POST")).toList();
                if (posts.size() != 1 || posts.getFirst().status != 201 || !posts.getFirst().bearer)
                    throw new IllegalStateException("Expected one successful authenticated POST");
                ContestCall post = posts.getFirst();
                if (post.submitted.size() != 8 || post.submitted.has("organizerId") || post.submitted.path("allowParticipantVoting").asBoolean(true)
                        || !post.submitted.path("registrationStartsAt").asString().equals("2020-01-01T08:00:00.000Z"))
                    throw new IllegalStateException("Form JSON or local-to-UTC conversion differs from contract");
                JsonNode created = JSON.readTree(page.call("Network.getResponseBody", Map.of("requestId", post.id)).path("body").asString());
                String contestId = created.path("id").asString();
                if (!created.path("organizerId").asString().equals(profileId)) throw new IllegalStateException("Wrong organizer profile");
                pass("real Flutter POST returns 201, uses the access token, converts local time to UTC and refreshes the list");
                page.click("Detalii concurs " + title); page.text("Detalii concurs"); page.text(title);
                page.text("Tema și regulamentul din testul real Flutter."); page.text("01.01.2020 10:00");
                page.text("03.01.2020 10:00"); page.text("Nepermis");
                pass("public detail GET displays stored metadata and all four dates in browser local time");
                Path results = Path.of("tests/results"); Files.createDirectories(results);
                Files.write(results.resolve("contests-detail.png"), Base64.getDecoder().decode(
                        page.call("Page.captureScreenshot", Map.of("format", "png")).path("data").asString()));
                restartService();
                page.home(); page.click("Logout"); page.text("Bine ai venit în SnapQuest");
                int start = page.api.size(); page.click("Login"); credentials(page, organizer, false);
                if (!profileId.equals(page.profile(organizer, start))) throw new IllegalStateException("Reauthentication duplicated profile");
                page.click("Concursuri"); page.text(title); page.click("Detalii concurs " + title); page.text(title);
                if (page.contests.stream().noneMatch(c -> c.path.endsWith(contestId) && c.status == 200))
                    throw new IllegalStateException("Persisted detail was not fetched");
                pass("after a real Swarm restart and logout/login the same profile and persisted contest are displayed");
                page.home(); page.click("Logout"); page.text("Bine ai venit în SnapQuest");
                start = page.api.size(); page.click("Login"); credentials(page, fixtures.path("participant"), false);
                page.profile(fixtures.path("participant"), start); page.noCreate();
                page.click("Concursuri"); page.text(title); page.noCreate();
                pass("participant can read contests but has no create action in home or list");
                for (int attempt = 0; attempt < 200 && page.contests.stream().anyMatch(c -> c.status == 0); attempt++)
                    Thread.sleep(100);
                for (ContestCall call : page.contests) {
                    if (call.method.equals("GET") && (call.bearer || call.status != 200))
                        throw new IllegalStateException("Public GET failed: status=" + call.status + ", bearer=" + call.bearer);
                    if (!base.equals(call.origin)) throw new IllegalStateException("CORS origin mismatch");
                }
                if (!page.corsErrors.isEmpty()) throw new IllegalStateException("Unexpected API CORS errors");
                pass("browser GET/POST and profile requests complete with strict CORS and no CORS failures");
                Map<String, Object> report = new LinkedHashMap<>();
                report.put("passed", PASSED); report.put("count", PASSED.size()); report.put("contestId", contestId);
                report.put("organizerProfileId", profileId); report.put("corsErrors", page.corsErrors.size());
                Files.writeString(results.resolve("contests-browser.json"), JSON.writeValueAsString(report));
            }
        } finally {
            List<ProcessHandle> children = chrome.descendants().toList();
            chrome.destroy(); chrome.waitFor(10, TimeUnit.SECONDS);
            if (chrome.isAlive()) chrome.destroyForcibly().waitFor(10, TimeUnit.SECONDS);
            for (ProcessHandle child : children) if (child.isAlive()) child.destroy();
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
