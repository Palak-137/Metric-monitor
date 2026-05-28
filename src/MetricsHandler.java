import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

import java.io.IOException;
import java.io.OutputStream;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

public final class MetricsHandler implements HttpHandler {

    private static final String DEFAULT_TIME_RANGE = "1h";
    private static final long MAX_TIME_RANGE_SECONDS = 360L * 86_400L;

    private final DeploymentStore store;

    public MetricsHandler(DeploymentStore store) {
        this.store = store;
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        try {
            if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
                writeJson(exchange, 405, Json.error("method not allowed"));
                return;
            }

            Map<String, String> query = parseQuery(exchange.getRequestURI().getRawQuery());

            List<String> services = parseServices(query.get("services"));
            if (services.isEmpty()) {
                writeJson(exchange, 400, Json.error(
                        "services parameter is required and must be non-empty, e.g. ?services=billing-api,auth-service"));
                return;
            }

            String timeRange = query.getOrDefault("time_range", DEFAULT_TIME_RANGE);
            long windowSec;
            try {
                windowSec = parseTimeRangeSeconds(timeRange);
            } catch (IllegalArgumentException e) {
                writeJson(exchange, 400, Json.error("invalid time_range: " + e.getMessage()));
                return;
            }

            if (windowSec > MAX_TIME_RANGE_SECONDS) {
                windowSec = MAX_TIME_RANGE_SECONDS;
                timeRange = "360d";
            }

            long nowSec = Instant.now().getEpochSecond();
            long startSec = nowSec - windowSec;

            List<Deployment> inWindow = store.findInWindow(startSec, nowSec);
            Map<String, List<Deployment>> byService = new LinkedHashMap<>();
            for (String s : services) {
                byService.put(s, new ArrayList<>());
            }
            for (Deployment d : inWindow) {
                String key = matchRequestedService(d.service(), services);
                if (key != null) {
                    byService.get(key).add(d);
                }
            }

            String body = renderMetrics(timeRange, startSec, nowSec, byService);
            writeJson(exchange, 200, body);
        } catch (Exception e) {
            writeJson(exchange, 500, Json.error("internal error: " + e.getMessage()));
        }
    }

    private static String renderMetrics(String timeRange, long startSec, long endSec, Map<String, List<Deployment>> byService) {
        StringBuilder sb = new StringBuilder();
        sb.append('{');
        sb.append("\"time_range\":\"").append(timeRange).append("\",");
        sb.append("\"window_start\":\"").append(Instant.ofEpochSecond(startSec)).append("\",");
        sb.append("\"window_end\":\"").append(Instant.ofEpochSecond(endSec)).append("\",");
        sb.append("\"services\":[");
        boolean first = true;
        for (Map.Entry<String, List<Deployment>> entry : byService.entrySet()) {
            if (!first) sb.append(',');
            first = false;
            sb.append(serviceMetricsJson(entry.getKey(), entry.getValue()));
        }
        sb.append("]}");
        return sb.toString();
    }

    private static String serviceMetricsJson(String service, List<Deployment> events) {
        int total = events.size();
        List<Deployment> completed = events.stream()
                .filter(d -> !"in_progress".equalsIgnoreCase(d.status()))
                .collect(Collectors.toList());
        long failed = events.stream().filter(d -> "failed".equalsIgnoreCase(d.status())).count();
        double failureRate = completed.isEmpty() ? 0.0 : (double) failed / completed.size();
        int p95 = p95Duration(completed);

        StringBuilder sb = new StringBuilder();
        sb.append('{');
        sb.append("\"service\":\"").append(service).append("\",");
        sb.append("\"deployment_frequency\":").append(total).append(',');
        sb.append("\"failure_rate\":").append(String.format(java.util.Locale.ROOT, "%.4f", failureRate)).append(',');
        sb.append("\"p95_duration_seconds\":").append(p95);
        sb.append('}');
        return sb.toString();
    }

    // Nearest-rank percentile: sort ascending, pick element at ceil(0.95 * n).
    private static int p95Duration(List<Deployment> completed) {
        if (completed.isEmpty()) return 0;
        int[] sorted = completed.stream().mapToInt(Deployment::duration).sorted().toArray();
        int rank = (int) Math.ceil(0.95 * sorted.length);
        return sorted[Math.max(0, rank - 1)];
    }

    // Comma-separated, trimmed, case-preserved, duplicates removed (in first-seen order).
    static List<String> parseServices(String raw) {
        if (raw == null || raw.isBlank()) return List.of();
        List<String> out = new ArrayList<>();
        for (String part : Arrays.asList(raw.split(","))) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty() && !out.contains(trimmed)) out.add(trimmed);
        }
        return out;
    }

    // Match an event's service against the requested list, case-insensitive.
    // Returns the requested-list spelling (so the response key matches the request).
    private static String matchRequestedService(String eventService, List<String> requested) {
        for (String r : requested) {
            if (r.equalsIgnoreCase(eventService)) return r;
        }
        return null;
    }

    // Accepts <number><unit> where unit is s, m, h, or d. e.g. "30s", "15m", "1h", "7d".
    static long parseTimeRangeSeconds(String s) {
        if (s == null || s.isEmpty()) throw new IllegalArgumentException("empty");
        char unit = s.charAt(s.length() - 1);
        String numPart = s.substring(0, s.length() - 1);
        long n;
        try {
            n = Long.parseLong(numPart);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("expected <number><s|m|h|d>, got: " + s);
        }
        if (n < 0) throw new IllegalArgumentException("must be non-negative");
        return switch (unit) {
            case 's' -> n;
            case 'm' -> n * 60L;
            case 'h' -> n * 3_600L;
            case 'd' -> n * 86_400L;
            default -> throw new IllegalArgumentException("unknown unit '" + unit + "', use s/m/h/d");
        };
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
