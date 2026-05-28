import com.sun.net.httpserver.HttpServer;

import java.net.InetSocketAddress;

public class App {
    public static void main(String[] args) throws Exception {
        int port = Integer.parseInt(System.getProperty("port", System.getenv().getOrDefault("PORT", "8080")));

        DeploymentStore store = DeploymentStore.seeded();

        HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);
        server.createContext("/deployments", new DeploymentHandler(store));
        server.createContext("/metric", new MetricsHandler(store));
        server.setExecutor(null);
        server.start();

        System.out.println("deployments service listening on http://localhost:" + port);
        System.out.println("  GET /deployments");
        System.out.println("  GET /deployments?service=billing-api&status=failed");
        System.out.println("  GET /deployments/deploy_019");
        System.out.println("  GET /metric?services=billing-api,auth-service");
        System.out.println("  GET /metric?services=billing-api&time_range=30d");
    }
}
