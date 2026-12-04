package in.maithilart.maithileventbus.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import in.maithilart.maithileventbus.security.GatewayVerificationFilter;
import in.maithilart.maithileventbus.security.InternalSecurityFilter;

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
	SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
		http
				.csrf(csrf -> csrf.disable())
				.sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
				.formLogin(form -> form.disable())
				.httpBasic(basic -> basic.disable())
				.addFilterBefore(internalSecurityFilter, UsernamePasswordAuthenticationFilter.class)
				.addFilterAfter(gatewayVerificationFilter, InternalSecurityFilter.class)
				.authorizeHttpRequests(auth -> auth
						.requestMatchers("/actuator/**").permitAll()
						.requestMatchers("/eventbus/api/admin/**").hasRole("ADMIN")
						.requestMatchers("/eventbus/api/internal/**").permitAll()
						.anyRequest().denyAll());

		return http.build();
	}
}
