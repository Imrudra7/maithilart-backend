package in.maithilart.common.grpc.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.HashMap;
import java.util.Map;

@ConfigurationProperties(prefix = "maithil.grpc")
public class MaithilGrpcProperties {

    private boolean enabled = false;
    private Server server = new Server();
    private long deadlineMs = 5000L;
    private Map<String, String> targets = new HashMap<>(Map.of(
        "user", "localhost:9084",
        "product", "localhost:9085",
        "cart", "localhost:9086",
        "order", "localhost:9087",
        "inventory", "localhost:9089"
    ));

    public static class Server {
        private int port = 0;

        public int getPort() { return port; }
        public void setPort(int port) { this.port = port; }
    }

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }

    public Server getServer() { return server; }
    public void setServer(Server server) { this.server = server; }

    public long getDeadlineMs() { return deadlineMs; }
    public void setDeadlineMs(long deadlineMs) { this.deadlineMs = deadlineMs; }

    public Map<String, String> getTargets() { return targets; }
    public void setTargets(Map<String, String> targets) { this.targets = targets; }

    public String resolveTarget(String serviceKey, String defaultTarget) {
        if (targets != null) {
            String configured = targets.get(serviceKey);
            if (configured != null && !configured.isBlank()) {
                return configured.trim();
            }
        }
        return defaultTarget;
    }
}
