package in.maithilart.common.grpc.config;

import io.grpc.BindableService;
import io.grpc.Server;
import io.grpc.ServerBuilder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.TimeUnit;

public class MaithilGrpcServerLifecycle implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(MaithilGrpcServerLifecycle.class);

    private final MaithilGrpcProperties properties;
    private final String internalSecret;
    private final List<BindableService> services;
    private volatile Server server;
    private volatile boolean running = false;

    public MaithilGrpcServerLifecycle(
            MaithilGrpcProperties properties,
            String internalSecret,
            List<BindableService> services) {
        this.properties = properties;
        this.internalSecret = internalSecret;
        this.services = services;
    }

    @Override
    public void start() {
        int port = properties.getServer().getPort();
        if (!properties.isEnabled() || port <= 0 || services == null || services.isEmpty()) {
            return;
        }
        try {
            ServerBuilder<?> builder = ServerBuilder.forPort(port)
                    .intercept(MaithilGrpcSecurityInterceptors.serverInterceptor(internalSecret));
            for (BindableService svc : services) {
                builder.addService(svc);
            }
            this.server = builder.build().start();
            this.running = true;
            log.info("MaithilArt gRPC Server started on port {} with {} service(s)", port, services.size());
        } catch (IOException e) {
            throw new IllegalStateException("Failed to start MaithilArt gRPC Server on port " + port, e);
        }
    }

    @Override
    public void stop() {
        if (server != null) {
            log.info("Shutting down MaithilArt gRPC Server...");
            server.shutdown();
            try {
                if (!server.awaitTermination(10, TimeUnit.SECONDS)) {
                    server.shutdownNow();
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                server.shutdownNow();
            }
        }
        running = false;
    }

    @Override
    public boolean isRunning() {
        return running;
    }
}
