package in.maithilart.common.logging;

import in.maithilart.common.aspect.LoggingAspect;
import org.springframework.aop.Advisor;
import org.springframework.aop.support.DefaultPointcutAdvisor;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Auto-configuration that wires standardized HTTP API tracing, AOP call-flow Advisor,
 * and dynamic masking properties across ALL MaithilArt microservices automatically
 * (including services that don't scan in.maithilart.common).
 */
@AutoConfiguration
@EnableConfigurationProperties(MaithilLoggingProperties.class)
@ConditionalOnProperty(prefix = "maithil.logging", name = "enabled", havingValue = "true", matchIfMissing = true)
public class MaithilLoggingAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public LogPayloadFormatter maithilLogPayloadFormatter(MaithilLoggingProperties properties) {
        return new LogPayloadFormatter(properties);
    }

    @Bean
    @ConditionalOnMissingBean
    public LoggingAspect maithilLoggingAspect(MaithilLoggingProperties properties,
                                              LogPayloadFormatter formatter) {
        return new LoggingAspect(properties, formatter);
    }

    @Bean(name = "maithilLoggingAdvisor")
    @ConditionalOnMissingBean(name = "maithilLoggingAdvisor")
    @ConditionalOnClass(DefaultPointcutAdvisor.class)
    public Advisor maithilLoggingAdvisor(MaithilLoggingProperties properties,
                                         LoggingAspect loggingAspect) {
        DefaultPointcutAdvisor advisor = new DefaultPointcutAdvisor(
                LoggingAspect.createPointcut(properties),
                loggingAspect
        );
        advisor.setOrder(1);
        return advisor;
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    @ConditionalOnClass(name = "jakarta.servlet.Filter")
    static class ServletTraceFilterConfiguration {

        @Bean
        @ConditionalOnMissingBean
        public StandardHttpTraceFilter maithilStandardHttpTraceFilter(MaithilLoggingProperties properties) {
            return new StandardHttpTraceFilter(properties);
        }
    }
}
