package in.maithilart.batch.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import in.maithilart.batch.security.GatewayVerificationFilter;
import in.maithilart.batch.security.InternalSecurityFilter;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity(prePostEnabled = true)
public class SecurityConfig {

    private final GatewayVerificationFilter gatewayVerificationFilter;
    private final InternalSecurityFilter internalSecurityFilter;

    public SecurityConfig(GatewayVerificationFilter gatewayVerificationFilter,
                          InternalSecurityFilter internalSecurityFilter) {
        this.gatewayVerificationFilter = gatewayVerificationFilter;
        this.internalSecurityFilter = internalSecurityFilter;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
            .csrf(AbstractHttpConfigurer::disable)
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .formLogin(AbstractHttpConfigurer::disable)
            .httpBasic(AbstractHttpConfigurer::disable)
            .addFilterBefore(internalSecurityFilter, UsernamePasswordAuthenticationFilter.class)
            .addFilterAfter(gatewayVerificationFilter, InternalSecurityFilter.class)
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/actuator/**").permitAll()
                .requestMatchers("/batch/api/internal/**").permitAll()
                .requestMatchers("/batch/api/admin/**").hasRole("ADMIN")
                .anyRequest().denyAll()
            );

        return http.build();
    }
}
