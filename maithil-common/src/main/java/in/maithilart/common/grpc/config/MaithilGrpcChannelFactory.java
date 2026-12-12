package in.maithilart.common.grpc.config;

import io.grpc.ManagedChannel;
import io.grpc.ManagedChannelBuilder;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

public class MaithilGrpcChannelFactory {

    private static final Logger log = LoggerFactory.getLogger(MaithilGrpcChannelFactory.class);

    private final MaithilGrpcProperties properties;
    private final String internalSecret;
    private final Map<String, ManagedChannel> channels = new ConcurrentHashMap<>();

    public MaithilGrpcChannelFactory(MaithilGrpcProperties properties, String internalSecret) {
        this.properties = properties;
        this.internalSecret = internalSecret;
    }

    public boolean isEnabled() {
        return properties.isEnabled();
    }

    public long getDeadlineMs() {
        return Math.max(1000L, properties.getDeadlineMs());
    }

    public ManagedChannel getChannel(String serviceKey, String defaultTarget) {
        String target = properties.resolveTarget(serviceKey, defaultTarget);
        return channels.computeIfAbsent(target, t -> {
            log.info("Creating gRPC HTTP/2 ManagedChannel for [{}] -> {}", serviceKey, t);
            return ManagedChannelBuilder.forTarget(t)
                    .usePlaintext()
                    .intercept(MaithilGrpcSecurityInterceptors.clientInterceptor(internalSecret))
                    .keepAliveTime(30, TimeUnit.SECONDS)
                    .keepAliveTimeout(10, TimeUnit.SECONDS)
                    .keepAliveWithoutCalls(true)
                    .build();
        });
    }

    @PreDestroy
    public void shutdown() {
        channels.forEach((target, channel) -> {
            try {
                channel.shutdown().awaitTermination(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                channel.shutdownNow();
            } catch (Exception ex) {
                log.warn("Error shutting down gRPC channel {}: {}", target, ex.getMessage());
            }
        });
        channels.clear();
    }
}
