package in.maithilart.common.grpc.config;

import io.grpc.BindableService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

import java.util.List;

@AutoConfiguration
@ConditionalOnClass(name = "io.grpc.ManagedChannel")
@EnableConfigurationProperties(MaithilGrpcProperties.class)
public class MaithilGrpcAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public MaithilGrpcChannelFactory maithilGrpcChannelFactory(
            MaithilGrpcProperties properties,
            @Value("${internal.secret:}") String internalSecret) {
        return new MaithilGrpcChannelFactory(properties, internalSecret);
    }

    @Bean
    @ConditionalOnMissingBean
    public MaithilGrpcServerLifecycle maithilGrpcServerLifecycle(
            MaithilGrpcProperties properties,
            @Value("${internal.secret:}") String internalSecret,
            ObjectProvider<BindableService> serviceProvider) {
        List<BindableService> services = serviceProvider.orderedStream().toList();
        return new MaithilGrpcServerLifecycle(properties, internalSecret, services);
    }
}
