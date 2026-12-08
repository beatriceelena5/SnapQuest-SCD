import java.net.URI;
import java.net.http.WebSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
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
                        for (Map.Entry<String, JsonNode> entry : request.path("headers").properties()) {
                            if (entry.getKey().equalsIgnoreCase("authorization")) call.bearer = entry.getValue().asString().startsWith("Bearer ");
                        }
                        if (verb.equals("POST")) call.submitted = JSON.readTree(request.path("postData").asString());
                        contestsById.put(id, call); contests.add(call);
                    }
                } else if (method.equals("Network.responseReceived") && contestsById.containsKey(id)) {
                    ContestCall call = contestsById.get(id);
                    JsonNode response = params.path("response");
                    call.status = response.path("status").asInt();
                    for (Map.Entry<String, JsonNode> entry : response.path("headers").properties()) {
                        if (entry.getKey().equalsIgnoreCase("access-control-allow-origin")) call.origin = entry.getValue().asString();
                    }
                } else if (method.equals("Network.loadingFailed") && contestsById.containsKey(id) && params.has("corsErrorStatus")) {
                    corsErrors.add("Contest API CORS failure");
                }
            }
            return super.onText(socket, data, last);
        }

        void chooseFalse() throws Exception {
            String find = "Array.from(document.querySelectorAll('[role=combobox],[role=button]')).find(e=>(e.getAttribute('aria-label')||e.textContent).includes('Allow Participant Voting'))";
            await("required participant voting choice", "!!(" + find + ")");
            tap(find);
            String item = "Array.from(document.querySelectorAll('[role=option],[role=menuitem],[role=button]')).find(e=>(e.getAttribute('aria-label')||e.textContent).trim()==='Not Allowed')";
            await("explicit Not Allowed choice", "!!(" + item + ")");
            tap(item);
        }

        String profile(JsonNode identity, int start) throws Exception {
            return initializedProfile(this, identity, start);
        }

        void selectYear(int year) throws Exception {
            clickPrefix("Select year");
            await("calendar year grid", BUTTONS + ".some(e=>/^\\d{4}$/.test((e.getAttribute('aria-label')||e.textContent).trim()))");
            for (int attempt = 0; attempt < 30; attempt++) {
                if (js("!!(" + action(Integer.toString(year)) + ")").asBoolean()) {
                    click(Integer.toString(year));
                    await("selected calendar year", BUTTONS + ".some(e=>{const n=(e.getAttribute('aria-label')||e.textContent).trim();return n.startsWith('Select year')&&n.includes('" + year + "')})");
                    return;
                }
                // The year grid is lazy. Scroll over a visible year button's
                // measured bounds, rather than a hard-coded calendar position.
                JsonNode point = js("(()=>{const items=" + BUTTONS + ".filter(e=>/^\\d{4}$/.test((e.getAttribute('aria-label')||e.textContent).trim()));const e=items.find(e=>{const r=e.getBoundingClientRect();return r.width>0&&r.top>0&&r.bottom<innerHeight});if(!e)return null;const r=e.getBoundingClientRect();return {x:r.x+r.width/2,y:r.y+r.height/2,year:Number((e.getAttribute('aria-label')||e.textContent).trim())}})()");
                if (point.isNull()) throw new IllegalStateException("No accessible year grid control");
                call("Input.dispatchMouseEvent", Map.of("type", "mouseWheel", "x", point.path("x").asDouble(), "y", point.path("y").asDouble(),
                        "deltaX", 0, "deltaY", year < point.path("year").asInt() ? -240 : 240));
                Thread.sleep(100);
            }
            fail("calendar year " + year);
        }

        String monthLabel() throws Exception {
            String find = BUTTONS + ".find(e=>(e.getAttribute('aria-label')||e.textContent).trim().startsWith('Select year'))";
            await("calendar month selector", "!!(" + find + ")");
            return js("(" + find + ").getAttribute('aria-label')||(" + find + ").textContent").asString();
        }

        void selectDateTime(String label, LocalDateTime value) throws Exception {
            click("Select " + label);
            selectYear(value.getYear());
            String targetMonth = value.format(DateTimeFormatter.ofPattern("MMMM uuuu", Locale.US));
            for (int attempt = 0; !monthLabel().contains(targetMonth); attempt++) {
                if (attempt >= 12) throw new IllegalStateException("Calendar did not reach the expected month");
                String previous = monthLabel();
                int shownMonth = 0;
                for (int month = 1; month <= 12; month++) {
                    String name = java.time.Month.of(month).getDisplayName(java.time.format.TextStyle.FULL, Locale.US);
                    if (previous.contains(name + " ")) shownMonth = month;
                }
                if (shownMonth == 0) throw new IllegalStateException("Calendar month label is not accessible");
                click(shownMonth > value.getMonthValue() ? "Previous month" : "Next month");
                String oldLabel = JSON.writeValueAsString(previous);
                await("calendar month changes", BUTTONS + ".some(e=>{const n=(e.getAttribute('aria-label')||e.textContent).trim();return n.startsWith('Select year')&&n!==" + oldLabel + "})");
            }
            String day = value.getDayOfMonth() + ", " + value.format(DateTimeFormatter.ofPattern("EEEE, MMMM d, uuuu", Locale.US));
            clickPrefix(day);
            click("Next");
            text("Select Time");
            setClockValue("Select hours", value.getHour(), 24);
            setClockValue("Select minutes", value.getMinute(), 60);
            click("Set Time");
            await("date/time picker closed", "!document.querySelector('[role=dialog]')");
            header();
        }

        void setClockValue(String label, int target, int modulus) throws Exception {
            String find = "Array.from(document.querySelectorAll('[role=slider],input[type=range]')).find(e=>((e.getAttribute('aria-valuetext')||'')+' '+(e.getAttribute('aria-label')||'')).includes("
                    + JSON.writeValueAsString(label) + "))";
            // Flutter briefly disables native accessibility sliders after a
            // pointer gesture. Wait for the browser control before focusing it.
            await("enabled accessible time picker control " + label, "!!(" + find + ")&&!(" + find + ").disabled");
            for (int attempt = 0; attempt <= modulus; attempt++) {
                String current = js("(" + find + ").getAttribute('aria-valuetext')||(" + find + ").getAttribute('aria-label')").asString();
                Matcher number = Pattern.compile("(\\d{1,2})\\s*$").matcher(current);
                if (!number.find()) throw new IllegalStateException("Time picker has no accessible numeric value");
                int selected = Integer.parseInt(number.group(1));
                if (selected == target) return;
                String key = (target - selected + modulus) % modulus <= modulus / 2 ? "ArrowUp" : "ArrowDown";
                js("(" + find + ").focus({preventScroll:true});true");
                call("Input.dispatchKeyEvent", Map.of("type", "keyDown", "key", key, "code", key));
                call("Input.dispatchKeyEvent", Map.of("type", "keyUp", "key", key, "code", key));
                await("time picker value changes", "((" + find + ").getAttribute('aria-valuetext')||(" + find + ").getAttribute('aria-label'))!==" + JSON.writeValueAsString(current));
            }
            fail("time picker value " + target);
        }

    }

    static String contestContainer(String stack) throws Exception {
        Process process = new ProcessBuilder("docker", "ps", "--quiet", "--filter", "label=com.docker.swarm.service.name=" + stack + "_contest-service")
                .redirectError(ProcessBuilder.Redirect.DISCARD).start();
        String result = new String(process.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).trim();
        if (process.waitFor() != 0) throw new IllegalStateException("Unable to inspect Contest Service containers");
        return result;
    }

    static void restartService() throws Exception {
        String stack = System.getenv().getOrDefault("STACK_NAME", "snapquest-setup-check");
        String before = contestContainer(stack);
        if (before.isBlank() || before.contains("\n")) throw new IllegalStateException("Expected exactly one Contest Service container before restart");
        System.out.println("NOTICE forcing replacement of " + stack + "_contest-service only; this temporarily interrupts Contest API requests");
        Process update = new ProcessBuilder("docker", "service", "update", "--force", "--detach=true", stack + "_contest-service")
                .redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD).start();
        if (update.waitFor() != 0) throw new IllegalStateException("Swarm restart failed");
        String api = System.getenv().getOrDefault("CONTEST_PUBLIC_URL", "http://localhost:8081");
        for (int attempt = 0; attempt < 90; attempt++) {
            String current = contestContainer(stack);
            if (!current.isBlank() && !current.contains("\n") && !current.equals(before)) {
                try {
                    if (request(api + "/actuator/health/readiness", "GET").path("status").asString().equals("UP")) return;
                } catch (Exception notReady) { /* Wait for the replacement task, never the draining old one. */ }
            }
            Thread.sleep(1000);
        }
        throw new IllegalStateException("Contest Service replacement did not become ready");
    }

    public static void main(String[] args) throws Exception {
        PASSED.clear();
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
            for (int attempt = 0; attempt < 100 && !Files.exists(portFile); attempt++) Thread.sleep(100);
            String devtools = "http://localhost:" + Files.readAllLines(portFile).getFirst();
            JsonNode target = request(devtools + "/json/new?about:blank", "PUT");
            try (ContestPage page = new ContestPage(target.path("webSocketDebuggerUrl").asString())) {
                page.call("Network.enable", Map.of()); page.call("Accessibility.enable", Map.of());
                page.call("Emulation.setTimezoneOverride", Map.of("timezoneId", "Europe/Bucharest"));
                page.call("Page.navigate", Map.of("url", base + "/"));
                page.text("Welcome to SnapQuest"); page.header(); page.noCreate();
                page.navigate("Contests"); page.listLoaded();
                if (page.contests.isEmpty() || page.contests.getFirst().bearer || page.contests.getFirst().status != 200)
                    throw new IllegalStateException("Expected completed public list GET without bearer");
                page.noCreate();
                pass("modernized anonymous Flutter loads the public list and one persistent header without organizer controls");
                page.click("Login");
                page.await("Keycloak login form", "!!document.querySelector('#username')");
                String query = URI.create(page.js("location.href").asString()).getRawQuery();
                if (!query.contains("client_id=snapquest-web") || !query.contains("response_type=code") || !query.contains("code_challenge_method=S256"))
                    throw new IllegalStateException("Expected Authorization Code + PKCE S256");
                credentials(page, organizer, false);
                String profileId = page.profile(organizer, 0);
                pass("organizer Code+PKCE login automatically initializes and reads the real five-field profile");
                page.navigate("Create Contest"); page.text("Contest Information");
                page.click("Save Contest"); page.text("Enter a title."); page.text("Choose an option."); page.text("Select a date and time.");
                if (page.contests.stream().anyMatch(call -> call.method.equals("POST"))) throw new IllegalStateException("Invalid form submitted");
                pass("empty form requires text, all dates and an explicit Boolean without a POST");
                String title = fixtures.path("title").asString();
                String description = "The photography theme and descriptive rules from the real Flutter browser test.";
                page.fill("Title", title); page.fill("Description", description);
                Map<String, LocalDateTime> localDates = new LinkedHashMap<>();
                localDates.put("registrationStartsAt", LocalDateTime.of(2020, 1, 1, 10, 0));
                localDates.put("registrationEndsAt", LocalDateTime.of(2020, 1, 10, 10, 0));
                localDates.put("judgingStartsAt", LocalDateTime.of(2020, 1, 2, 10, 0));
                localDates.put("judgingEndsAt", LocalDateTime.of(2020, 1, 3, 10, 0));
                page.selectDateTime("Registration Start", localDates.get("registrationStartsAt"));
                page.selectDateTime("Registration End", localDates.get("registrationEndsAt"));
                page.selectDateTime("Judging Start", localDates.get("judgingStartsAt"));
                page.selectDateTime("Judging End", localDates.get("judgingEndsAt"));
                page.fill("Public Vote Limit", "2"); page.chooseFalse();
                pass("all four historical overlapping dates are selected through the calendar and accessible time-picker controls");
                page.click("Save Contest"); page.text("Contest created successfully");
                page.search(title); page.listLoaded(); page.content(title);
                List<ContestCall> posts = page.contests.stream().filter(call -> call.method.equals("POST")).toList();
                if (posts.size() != 1 || posts.getFirst().status != 201 || !posts.getFirst().bearer)
                    throw new IllegalStateException("Expected one successful authenticated POST");
                ContestCall post = posts.getFirst();
                if (post.submitted.size() != 8 || post.submitted.has("organizerId") || post.submitted.path("allowParticipantVoting").asBoolean(true)
                        || post.submitted.path("publicVoteLimit").asInt() != 2)
                    throw new IllegalStateException("Form JSON differs from the eight-field contract");
                Map<String, String> timestamps = new LinkedHashMap<>();
                for (Map.Entry<String, LocalDateTime> date : localDates.entrySet()) {
                    OffsetDateTime submitted = OffsetDateTime.parse(post.submitted.path(date.getKey()).asString());
                    if (!submitted.getOffset().equals(ZoneOffset.UTC) || !submitted.toInstant().equals(date.getValue().atZone(ZoneId.of("Europe/Bucharest")).toInstant()))
                        throw new IllegalStateException("Incorrect local-to-UTC conversion for " + date.getKey());
                    timestamps.put(date.getKey(), submitted.toInstant().toString());
                }
                JsonNode created = JSON.readTree(page.call("Network.getResponseBody", Map.of("requestId", post.id)).path("body").asString());
                String contestId = created.path("id").asString();
                if (created.size() != 10 || !created.path("organizerId").asString().equals(profileId)) throw new IllegalStateException("Wrong contest owner or response shape");
                pass("real Flutter POST returns 201, uses the access token, converts all four dates to UTC and refreshes the list");
                page.click("View details for " + title); page.text("Contest Details"); page.content(title); page.text(description);
                for (LocalDateTime local : localDates.values()) page.text(local.format(DateTimeFormatter.ofPattern("dd MMM uuuu, HH:mm", Locale.US)));
                page.text("Not Allowed"); page.header();
                pass("public detail GET displays stored metadata and all four dates in browser local time");
                Path results = Path.of("tests/results"); Files.createDirectories(results);
                Files.write(results.resolve("contests-detail.png"), Base64.getDecoder().decode(page.call("Page.captureScreenshot", Map.of("format", "png")).path("data").asString()));
                String mixedCase = title.toUpperCase(Locale.ROOT);
                page.search(mixedCase); page.listLoaded(); page.content(title);
                page.navigate("My Profile"); page.text(organizer.path("username").asString());
                if (!page.fieldValue("Search contests...").equals(mixedCase)) throw new IllegalStateException("Navigation lost the search query");
                page.navigate("Contests"); page.listLoaded(); page.content(title);
                page.search("sq-no-match-" + java.util.UUID.randomUUID()); page.text("No contests found"); page.clearSearch(); page.listLoaded();
                page.await("clearing restores the public collection", BUTTONS + ".some(e=>(e.getAttribute('aria-label')||e.textContent).startsWith('View details for '))");
                pass("case-insensitive title search works from details, survives profile navigation and supports no-results and clear");
                page.click("Logout"); page.text("Welcome to SnapQuest");
                page.search(mixedCase); page.listLoaded(); page.content(title); page.noCreate();
                page.click("View details for " + title); page.text("Contest Details"); page.content(title);
                pass("anonymous title search and details use the real public API after logout");
                int requestsBeforeRestart = page.contests.size();
                restartService();
                page.navigate("Contests"); page.search(title); page.listLoaded(); page.content(title);
                page.click("View details for " + title); page.text("Contest Details"); page.content(title);
                int start = page.api.size(); page.click("Login"); credentials(page, organizer, false);
                if (!profileId.equals(page.profile(organizer, start))) throw new IllegalStateException("Reauthentication duplicated profile");
                page.navigate("Contests"); page.search(title); page.listLoaded(); page.content(title); page.click("View details for " + title); page.text("Contest Details"); page.content(title);
                if (page.contests.subList(requestsBeforeRestart, page.contests.size()).stream().noneMatch(call -> call.path.endsWith(contestId) && call.status == 200)) throw new IllegalStateException("Persisted detail was not fetched");
                pass("real Swarm task replacement and reauthentication preserve the same profile and contest");
                page.click("Logout"); page.text("Welcome to SnapQuest");
                start = page.api.size(); page.click("Login"); credentials(page, fixtures.path("participant"), false);
                page.profile(fixtures.path("participant"), start); page.noCreate();
                page.navigate("Contests"); page.search(title); page.listLoaded(); page.content(title); page.noCreate();
                pass("participant reads contests but has no Create Contest action on the profile or list");
                page.call("Emulation.setDeviceMetricsOverride", Map.of("width", 390, "height", 844, "deviceScaleFactor", 1, "mobile", false));
                page.header(); page.noCreate(); page.navigate("My Profile"); page.text(fixtures.path("participant").path("username").asString());
                page.search(mixedCase); page.listLoaded(); page.content(title); page.noCreate();
                pass("compact navigation retains public search and role restrictions in the persistent header");
                for (int attempt = 0; attempt < 200 && page.contests.stream().anyMatch(call -> call.status == 0); attempt++) Thread.sleep(100);
                for (ContestCall call : page.contests) {
                    if (call.method.equals("GET") && (call.bearer || call.status != 200)) throw new IllegalStateException("Public GET failed or carried a bearer token");
                    if (!base.equals(call.origin)) throw new IllegalStateException("CORS origin mismatch");
                }
                if (!page.corsErrors.isEmpty()) throw new IllegalStateException("Unexpected API CORS errors");
                pass("browser GET/POST and profile requests complete with strict CORS and no CORS failures");
                Map<String, Object> report = new LinkedHashMap<>();
                report.put("status", "PASS"); report.put("frontendModernized", true); report.put("frontendUrl", base);
                report.put("passed", PASSED); report.put("count", PASSED.size()); report.put("contestId", contestId);
                report.put("organizerProfileId", profileId); report.put("timestamps", timestamps); report.put("corsErrors", page.corsErrors.size());
                Files.writeString(results.resolve("contests-browser.json"), JSON.writeValueAsString(report));
            }
        } finally {
            List<ProcessHandle> children = chrome.descendants().toList();
            chrome.destroy(); chrome.waitFor(10, TimeUnit.SECONDS);
            if (chrome.isAlive()) chrome.destroyForcibly().waitFor(10, TimeUnit.SECONDS);
            for (ProcessHandle child : children) if (child.isAlive()) child.destroy();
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
