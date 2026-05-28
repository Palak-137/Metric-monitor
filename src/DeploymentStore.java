import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.stream.Collectors;

public final class DeploymentStore {

    private final List<Deployment> deployments;

    public DeploymentStore(List<Deployment> deployments) {
        this.deployments = List.copyOf(deployments);
    }

    public List<Deployment> find(String service, String status) {
        return deployments.stream()
                .filter(d -> service == null || d.service().equalsIgnoreCase(service))
                .filter(d -> status == null || d.status().equalsIgnoreCase(status))
                .collect(Collectors.toList());
    }

    public Optional<Deployment> findById(String id) {
        return deployments.stream().filter(d -> d.id().equals(id)).findFirst();
    }

    public List<Deployment> findInWindow(long startSecInclusive, long endSecInclusive) {
        return deployments.stream()
                .filter(d -> {
                    long t = Instant.parse(d.timestamp()).getEpochSecond();
                    return t >= startSecInclusive && t <= endSecInclusive;
                })
                .collect(Collectors.toList());
    }

    // Deterministic seed: 300 events uniformly distributed over 2025-05-28 .. 2026-05-28.
    // Same data every restart (fixed RNG seed), enough to populate /metric for a 360-day window.
    public static DeploymentStore seeded() {
        final String[] services = {"billing-api", "auth-service", "web-frontend", "notifications", "search-api", "payments"};
        final String[] statuses = {"success", "failed", "rolled_back", "in_progress"};

        final long startSec = Instant.parse("2025-05-28T00:00:00Z").getEpochSecond();
        final long endSec   = Instant.parse("2026-05-28T00:00:00Z").getEpochSecond();
        final long span     = endSec - startSec;

        final int count = 300;
        final Random rnd = new Random(42L);

        List<Deployment> events = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            String service = services[rnd.nextInt(services.length)];
            String status  = statuses[rnd.nextInt(statuses.length)];
            int duration   = "in_progress".equals(status) ? 0 : 30 + rnd.nextInt(600);
            long ts        = startSec + (long) (rnd.nextDouble() * span);
            String iso     = Instant.ofEpochSecond(ts).toString();
            String sha     = randomSha(rnd);
            events.add(new Deployment("", service, status, duration, iso, sha));
        }

        events.sort(Comparator.comparing(Deployment::timestamp));

        List<Deployment> ordered = new ArrayList<>(events.size());
        for (int i = 0; i < events.size(); i++) {
            Deployment d = events.get(i);
            ordered.add(new Deployment(
                    String.format("deploy_%03d", i + 1),
                    d.service(), d.status(), d.duration(),
                    d.timestamp(), d.commit_sha()));
        }
        return new DeploymentStore(ordered);
    }

    private static String randomSha(Random r) {
        char[] hex = "0123456789abcdef".toCharArray();
        char[] out = new char[7];
        for (int i = 0; i < out.length; i++) out[i] = hex[r.nextInt(16)];
        return new String(out);
    }
}
