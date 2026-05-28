public record Deployment(
        String id,
        String service,
        String status,
        int duration,
        String timestamp,
        String commit_sha) {
}
