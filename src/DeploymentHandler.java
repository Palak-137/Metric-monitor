import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

import java.io.IOException;
import java.io.OutputStream;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public final class DeploymentHandler implements HttpHandler {

    private static final String BASE = "/deployments";

    private final DeploymentStore store;

    public DeploymentHandler(DeploymentStore store) {
        this.store = store;
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        try {
            if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
                writeJson(exchange, 405, Json.error("method not allowed"));
                return;
            }

            String path = exchange.getRequestURI().getPath();
            if (path.equals(BASE) || path.equals(BASE + "/")) {
                handleList(exchange);
                return;
            }

            if (path.startsWith(BASE + "/")) {
                String id = path.substring(BASE.length() + 1);
                if (id.contains("/")) {
                    writeJson(exchange, 404, Json.error("not found"));
                    return;
                }
                handleGet(exchange, id);
                return;
            }

            writeJson(exchange, 404, Json.error("not found"));
        } catch (Exception e) {
            writeJson(exchange, 500, Json.error("internal error: " + e.getMessage()));
        }
    }

    private void handleList(HttpExchange exchange) throws IOException {
        Map<String, String> query = parseQuery(exchange.getRequestURI().getRawQuery());
        List<Deployment> results = store.find(query.get("service"), query.get("status"));
        writeJson(exchange, 200, Json.of(results));
    }

    private void handleGet(HttpExchange exchange, String id) throws IOException {
        Optional<Deployment> found = store.findById(id);
        if (found.isEmpty()) {
            writeJson(exchange, 404, Json.error("deployment not found: " + id));
            return;
        }
        writeJson(exchange, 200, Json.of(found.get()));
    }

    private static Map<String, String> parseQuery(String raw) {
        Map<String, String> result = new HashMap<>();
        if (raw == null || raw.isEmpty()) return result;
        for (String pair : raw.split("&")) {
            int eq = pair.indexOf('=');
            if (eq < 0) continue;
            String key = URLDecoder.decode(pair.substring(0, eq), StandardCharsets.UTF_8);
            String value = URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8);
            if (!value.isEmpty()) result.put(key, value);
        }
        return result;
    }

    private static void writeJson(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }
}
