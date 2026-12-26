package in.maithilart.gateway.security;

import java.util.Arrays;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

@Component
public class ProdSecretValidator implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(ProdSecretValidator.class);

    private final Environment environment;

    @Value("${jwt.secret:}")
    private String jwtSecret;

    @Value("${gateway.secret:}")
    private String gatewaySecret;

    @Value("${maithil.security.strict-secrets:false}")
    private boolean strictSecrets;

    public ProdSecretValidator(Environment environment) {
        this.environment = environment;
    }

    @Override
    public void run(ApplicationArguments args) {
        log.info("MaithilArt API Gateway security check active (profiles={})",
                Arrays.toString(environment.getActiveProfiles()));
        boolean isProd = Arrays.stream(environment.getActiveProfiles())
                .anyMatch(p -> "prod".equalsIgnoreCase(p));

        if (!isProd) {
            return;
        }

        boolean defaultJwt = jwtSecret == null || jwtSecret.isBlank()
                || jwtSecret.contains("thisisaverybigsecuritykey");
        boolean defaultGateway = gatewaySecret == null || gatewaySecret.isBlank()
                || gatewaySecret.contains("code-is-rudra");

        if (defaultJwt || defaultGateway) {
            String msg = "CRITICAL SECURITY WARNING: Default fallback JWT_SECRET or GATEWAY_SECRET detected in 'prod' profile! Rotate them in .env immediately.";
            log.error(msg);
            if (strictSecrets) {
                throw new IllegalStateException(msg);
            }
        }
    }
}
