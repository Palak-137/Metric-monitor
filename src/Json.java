import java.util.List;

public final class Json {

    private Json() {}

    public static String of(Deployment d) {
        StringBuilder sb = new StringBuilder();
        sb.append('{');
        appendString(sb, "id", d.id()).append(',');
        appendString(sb, "service", d.service()).append(',');
        appendString(sb, "status", d.status()).append(',');
        appendNumber(sb, "duration", d.duration()).append(',');
        appendString(sb, "timestamp", d.timestamp()).append(',');
        appendString(sb, "commit_sha", d.commit_sha());
        sb.append('}');
        return sb.toString();
    }

    public static String of(List<Deployment> ds) {
        StringBuilder sb = new StringBuilder();
        sb.append('[');
        for (int i = 0; i < ds.size(); i++) {
            if (i > 0) sb.append(',');
            sb.append(of(ds.get(i)));
        }
        sb.append(']');
        return sb.toString();
    }

    public static String error(String message) {
        StringBuilder sb = new StringBuilder();
        sb.append('{');
        appendString(sb, "error", message);
        sb.append('}');
        return sb.toString();
    }

    private static StringBuilder appendString(StringBuilder sb, String key, String value) {
        sb.append('"').append(key).append("\":");
        if (value == null) {
            sb.append("null");
        } else {
            sb.append('"').append(escape(value)).append('"');
        }
        return sb;
    }

    private static StringBuilder appendNumber(StringBuilder sb, String key, int value) {
        return sb.append('"').append(key).append("\":").append(value);
    }

    private static String escape(String s) {
        StringBuilder out = new StringBuilder(s.length() + 8);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"'  -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                case '\b' -> out.append("\\b");
                case '\f' -> out.append("\\f");
                default -> {
                    if (c < 0x20) {
                        out.append(String.format("\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        return out.toString();
    }
}
