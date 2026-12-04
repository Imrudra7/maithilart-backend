package in.maithilart.payment.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import in.maithilart.payment.security.GatewayVerificationFilter;
import in.maithilart.payment.security.InternalSecurityFilter;


@Configuration
@EnableWebSecurity
@EnableMethodSecurity(prePostEnabled = true)
public class SecurityConfig {

	private final GatewayVerificationFilter gatewayVerificationFilter;
	private final InternalSecurityFilter internalSecurityFilter;

	
	public SecurityConfig(GatewayVerificationFilter gatewayVerificationFilter,
			InternalSecurityFilter internalSecurityFilter) {
		this.gatewayVerificationFilter=gatewayVerificationFilter;
		this.internalSecurityFilter=internalSecurityFilter;
	}

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {

        http
            // ❌ CSRF not needed for stateless REST
            .csrf(csrf -> csrf.disable())

            // ❌ No sessions
            .sessionManagement(sm ->
                sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS)
            )

            // ❌ Disable default login mechanisms
            .formLogin(form -> form.disable())
            .httpBasic(basic -> basic.disable())
         // 1. Sabse pehle Secret Filter lagao
            .addFilterBefore(internalSecurityFilter, UsernamePasswordAuthenticationFilter.class)
            
            // 2. Secret Filter ke TURANT BAAD Verification Filter lagao
            .addFilterAfter(gatewayVerificationFilter, InternalSecurityFilter.class)
            // ✅ Authorization rules
            .authorizeHttpRequests(auth -> auth              
            		 .requestMatchers("/actuator/**").permitAll()
            		 .requestMatchers("/payment/api/internal/**").permitAll()
            		 .requestMatchers("/payment/api/webhook").permitAll()
            		 .requestMatchers("/payment/api/public/**").permitAll() // gateway filter handles security
            		 .requestMatchers("/payment/api/admin/**").hasRole("ADMIN")
            		 .requestMatchers("/payment/api/**").hasRole("USER")
                     .anyRequest().denyAll()   // 🔐 VERY IMPORTANT
            );
        return http.build();
    }
}
