package ma.fiq.common.security;

import java.util.List;
import ma.fiq.common.error.ErrorCode;
import ma.fiq.common.error.ErrorWriter;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.SecurityFilterChain;

/** Security for internal services: every call carries a gateway- or service-minted token. The gateway opts out. */
@Configuration(proxyBeanMethods = false)
@EnableMethodSecurity
@ConditionalOnProperty(name = "fiq.resource-server", havingValue = "true", matchIfMissing = true)
public class ServiceSecurity {
    @Bean
    JwtDecoder jwtDecoder(InternalTokens tokens) {
        return tokens.decoder();
    }

    @Bean
    @Order(100)
    SecurityFilterChain services(HttpSecurity http, ErrorWriter errors) throws Exception {
        return http
            .csrf(c -> c.disable()) // no cookies reach internal services; the gateway enforces CSRF
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(a -> a
                .requestMatchers("/actuator/**", "/v3/api-docs/**", "/error").permitAll()
                .requestMatchers("/api/v1/public/**", "/api/trust/v1/**").permitAll()
                .requestMatchers("/internal/**").hasRole("SERVICE")
                .requestMatchers("/api/v1/admin/**").hasAnyRole("ADMIN", "MODERATOR")
                .anyRequest().hasRole("USER"))
            .oauth2ResourceServer(o -> o
                .authenticationEntryPoint((q, r, e) -> errors.write(r, ErrorCode.UNAUTHENTICATED))
                .accessDeniedHandler((q, r, e) -> errors.write(r, ErrorCode.ACCESS_DENIED))
                .jwt(j -> j.jwtAuthenticationConverter(jwt -> {
                    List<String> roles = jwt.getClaimAsStringList("roles");
                    return new JwtAuthenticationToken(jwt, roles == null ? List.of() : roles.stream().map(x -> new SimpleGrantedAuthority("ROLE_" + x)).toList());
                })))
            .exceptionHandling(x -> x
                .authenticationEntryPoint((q, r, e) -> errors.write(r, ErrorCode.UNAUTHENTICATED))
                .accessDeniedHandler((q, r, e) -> errors.write(r, ErrorCode.ACCESS_DENIED)))
            .build();
    }
}
