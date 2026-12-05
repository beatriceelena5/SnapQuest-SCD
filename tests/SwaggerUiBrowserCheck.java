import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Real Chrome / Swagger OAuth login and Try-it-out, using JDK 21's built-in CDP transport.
 * Run as a Java source file with the service's dependency classpath. No browser library is needed.
 */
public class SwaggerUiBrowserCheck {
    static final JsonMapper JSON = JsonMapper.builder().build();
    static final HttpClient HTTP = HttpClient.newHttpClient();

    static class Page implements WebSocket.Listener, AutoCloseable {
        final BlockingQueue<JsonNode> messages = new LinkedBlockingQueue<>();
        final StringBuilder buffer = new StringBuilder();
        WebSocket socket;
        int nextId;

        Page(String url) {
            socket = HTTP.newWebSocketBuilder().buildAsync(URI.create(url), this).join();
        }

        public void onOpen(WebSocket webSocket) { webSocket.request(1); }

        public CompletableFuture<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
            buffer.append(data);
            if (last) {
                messages.add(JSON.readTree(buffer.toString()));
                buffer.setLength(0);
            }
            webSocket.request(1);
            return CompletableFuture.completedFuture(null);
        }

        JsonNode call(String method, Map<String, ?> parameters) throws Exception {
            int id = ++nextId;
            socket.sendText(JSON.writeValueAsString(Map.of("id", id, "method", method, "params", parameters)), true).join();
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
            while (System.nanoTime() < deadline) {
                JsonNode message = messages.poll(1, TimeUnit.SECONDS);
                if (message != null && message.path("id").asInt() == id) {
                    if (message.has("error")) throw new IllegalStateException("Chrome protocol command failed: " + method);
                    return message.path("result");
                }
            }
            throw new IllegalStateException("Chrome protocol timeout: " + method);
        }

        JsonNode js(String expression) throws Exception {
            JsonNode result = call("Runtime.evaluate", Map.of("expression", expression, "awaitPromise", true,
                    "returnByValue", true, "userGesture", true));
            if (result.has("exceptionDetails")) throw new IllegalStateException("Browser JavaScript failed");
            return result.path("result").path("value");
        }

        void until(String expression) throws Exception {
            for (int attempt = 0; attempt < 150; attempt++) {
                if (js(expression).asBoolean()) return;
                Thread.sleep(200);
            }
            throw new IllegalStateException("Browser condition timed out");
        }

        public void close() {
            // Swagger closes the OAuth popup after receiving the authorization code.
            if (!socket.isOutputClosed()) socket.sendClose(WebSocket.NORMAL_CLOSURE, "done");
        }
    }

    static JsonNode request(String url, String method) throws Exception {
        var response = HTTP.send(HttpRequest.newBuilder(URI.create(url)).method(method,
                HttpRequest.BodyPublishers.noBody()).build(), HttpResponse.BodyHandlers.ofString());
        return JSON.readTree(response.body());
    }

    static void execute(Page page, String operation, String subject) throws Exception {
        String selector = "#operations-Users-" + operation;
        page.js("document.querySelector('" + selector + " .opblock-summary-control').click()");
        page.until("!!document.querySelector('" + selector + " .try-out__btn')");
        page.js("document.querySelector('" + selector + " .try-out__btn').click()");
        page.until("!!document.querySelector('" + selector + " .execute')");
        page.js("document.querySelector('" + selector + " .execute').click()");
        try {
            page.until("document.querySelector('" + selector + " .live-responses-table tbody .response-col_status')?.textContent.trim().startsWith('200') === true");
        } catch (IllegalStateException failure) {
            // Response data only; never log Swagger's request snippet or its Bearer token.
            System.out.println("Swagger response diagnostic " + operation + ": "
                    + page.js("document.querySelector('" + selector + " .live-responses-table')?.textContent").asString());
            throw failure;
        }
        String text = page.js("document.querySelector('" + selector + " .live-responses-table').textContent").asString();
        if (!text.contains(subject) || !text.contains("keycloakSubject")) throw new IllegalStateException("Swagger response does not match the authenticated user");
        System.out.println("PASS Swagger Try it out " + operation + ": HTTP 200, own profile");
    }

    public static void main(String[] args) throws Exception {
        JsonNode credentials = JSON.readTree(Files.readString(Path.of(args[0])));
        String base = System.getenv().getOrDefault("CONTEST_PUBLIC_URL", "http://localhost:8081");
        String binary = System.getenv().getOrDefault("CHROME_BINARY", "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome");
        Path profile = Files.createTempDirectory("snapquest-swagger-chrome-");
        Process chrome = new ProcessBuilder(binary, "--headless=new", "--no-first-run", "--no-default-browser-check",
                "--remote-debugging-port=0", "--window-size=1440,1200", "--user-data-dir=" + profile)
                .redirectErrorStream(true).redirectOutput(profile.resolve("chrome.log").toFile()).start();
        try {
            Path portFile = profile.resolve("DevToolsActivePort");
            for (int i = 0; i < 100 && !Files.exists(portFile); i++) Thread.sleep(100);
            String devtools = "http://localhost:" + Files.readAllLines(portFile).getFirst();
            JsonNode target = request(devtools + "/json/new?about:blank", "PUT");
            try (Page page = new Page(target.path("webSocketDebuggerUrl").asString())) {
                page.call("Page.navigate", Map.of("url", base + "/swagger-ui.html"));
                page.until("typeof window.ui !== 'undefined' && !!document.querySelector('.auth-wrapper .authorize')");
                page.js("document.querySelector('.auth-wrapper .authorize').click()");
                page.until("!!document.querySelector('.auth-container .authorize')");
                page.js("document.querySelector('.auth-container .authorize').click()");
                JsonNode login = null;
                for (int i = 0; i < 150 && login == null; i++) {
                    for (JsonNode candidate : request(devtools + "/json/list", "GET")) {
                        if (candidate.path("url").asString().contains("/realms/snapquest/")) login = candidate;
                    }
                    if (login == null) Thread.sleep(200);
                }
                if (login == null) throw new IllegalStateException("Swagger did not open the Keycloak login page");
                try (Page authentication = new Page(login.path("webSocketDebuggerUrl").asString())) {
                    authentication.until("!!document.querySelector('#username') && !!document.querySelector('#password')");
                    authentication.js("document.querySelector('#username').value=" + JSON.writeValueAsString(credentials.path("username").asString())
                            + ";document.querySelector('#password').value=" + JSON.writeValueAsString(credentials.path("password").asString())
                            + ";document.querySelector('#kc-login').click();true");
                    page.until("!!window.ui.authSelectors.authorized().toJS().keycloak?.token?.access_token");
                }
                System.out.println("PASS real Swagger Authorization Code + PKCE browser login");
                page.js("document.querySelector('.close-modal')?.click();true");
                page.until("!!document.querySelector('#operations-Users-initializeCurrentUserProfile')");
                execute(page, "initializeCurrentUserProfile", credentials.path("id").asString());
                execute(page, "getCurrentUserProfile", credentials.path("id").asString());
                // Capture only the response table; request snippets could contain a Bearer token.
                JsonNode box = page.js("(()=>{const e=document.querySelector('#operations-Users-getCurrentUserProfile .live-responses-table');e.scrollIntoView();const r=e.getBoundingClientRect();return {x:r.x+scrollX,y:r.y+scrollY,width:r.width,height:r.height,scale:1}})()");
                JsonNode screenshot = page.call("Page.captureScreenshot", Map.of("format", "png", "captureBeyondViewport", true,
                        "clip", JSON.convertValue(box, Map.class)));
                Path results = Path.of("tests/results");
                Files.createDirectories(results);
                Files.write(results.resolve("swagger-profile.png"), Base64.getDecoder().decode(screenshot.path("data").asString()));
                Files.writeString(results.resolve("swagger-browser.json"), "{\"login\":true,\"put\":200,\"get\":200}");
            }
        } finally {
            chrome.destroy();
            chrome.waitFor(10, TimeUnit.SECONDS);
            if (chrome.isAlive()) chrome.destroyForcibly();
            // Dedicated temporary browser profile; never touches the user's Chrome profile.
            try (var files = Files.walk(profile)) {
                for (Path path : files.sorted(java.util.Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
            }
        }
    }
}
