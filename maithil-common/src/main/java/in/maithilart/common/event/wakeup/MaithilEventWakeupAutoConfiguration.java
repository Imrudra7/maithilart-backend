package in.maithilart.common.event.wakeup;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executor;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;

import in.maithilart.common.constants.MaithilConstants;

@AutoConfiguration
public class MaithilEventWakeupAutoConfiguration {

    private static final Logger log = LoggerFactory.getLogger(MaithilEventWakeupAutoConfiguration.class);

    @Bean
    @ConditionalOnMissingBean
    public MaithilEventWakeupPublisher maithilEventWakeupPublisher(
            ObjectProvider<StringRedisTemplate> redisTemplateProvider) {
        return new MaithilEventWakeupPublisher(redisTemplateProvider.getIfAvailable());
    }

    @Bean
    @ConditionalOnBean(RedisConnectionFactory.class)
    @ConditionalOnProperty(name = "maithil.events.wakeup.enabled", havingValue = "true", matchIfMissing = true)
    @ConditionalOnMissingBean(name = "maithilEventWakeupListenerContainer")
    public RedisMessageListenerContainer maithilEventWakeupListenerContainer(
            RedisConnectionFactory connectionFactory,
            ApplicationEventPublisher eventPublisher,
            @Qualifier("maithilInternalIoExecutor") ObjectProvider<Executor> ioExecutorProvider) {

        RedisMessageListenerContainer container = new RedisMessageListenerContainer() {
            @Override
            public boolean isAutoStartup() {
                return false;
            }
        };
        container.setConnectionFactory(connectionFactory);
        Executor ioExecutor = ioExecutorProvider.getIfAvailable();
        if (ioExecutor != null) {
            container.setTaskExecutor(ioExecutor);
        }

        container.addMessageListener(
                (message, pattern) -> {
                    String payload = new String(message.getBody(), StandardCharsets.UTF_8);
                    eventPublisher.publishEvent(new MaithilEventPublishWakeupEvent(this, payload));
                },
                new ChannelTopic(MaithilConstants.EVENT_PUBLISH_WAKEUP_CHANNEL));

        container.addMessageListener(
                (message, pattern) -> {
                    String payload = new String(message.getBody(), StandardCharsets.UTF_8);
                    eventPublisher.publishEvent(new MaithilDeliveryWakeupEvent(this, payload));
                },
                new ChannelTopic(MaithilConstants.EVENT_DELIVERY_WAKEUP_CHANNEL));

        return container;
    }

    @Bean
    @ConditionalOnBean(name = "maithilEventWakeupListenerContainer")
    public ApplicationRunner maithilEventWakeupStarter(
            RedisConnectionFactory connectionFactory,
            RedisMessageListenerContainer maithilEventWakeupListenerContainer) {
        return args -> {
            try (RedisConnection conn = connectionFactory.getConnection()) {
                conn.ping();
                maithilEventWakeupListenerContainer.start();
                log.info("MaithilEventWakeup Redis Pub/Sub listener started (<10ms instant wakeup active)");
            } catch (Exception ex) {
                log.warn("Redis unavailable at startup; event wakeup falling back to @Scheduled polling: {}",
                        ex.getMessage());
            }
        };
    }
}
