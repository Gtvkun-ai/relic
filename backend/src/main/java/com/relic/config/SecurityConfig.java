package com.relic.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.SecurityFilterChain;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            JwtAuthenticationConverter jwtAuthenticationConverter,
            @Value("${RELIC_MANAGEMENT_PORT:-1}") int managementPort,
            @Value("${springdoc.api-docs.enabled:true}") boolean apiDocsEnabled,
            @Value("${springdoc.swagger-ui.enabled:true}") boolean swaggerUiEnabled
    ) throws Exception {
        http
                // V3 dùng Bearer token stateless, không dùng cookie authentication -> CSRF không áp dụng cho API này.
                .csrf(AbstractHttpConfigurer::disable)
                .cors(cors -> {
                })
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(authorize -> {
                    // V18: chỉ Prometheus/health trên cổng quản trị nội bộ, không mở qua API port.
                    authorize
                            .requestMatchers(request -> managementPort > 0 && request.getLocalPort()==managementPort
                                    && "GET".equals(request.getMethod())
                                    && (request.getRequestURI().equals("/actuator/prometheus") || request.getRequestURI().equals("/actuator/health")
                                    || request.getRequestURI().startsWith("/actuator/health/"))).permitAll()
                            .requestMatchers("/actuator", "/actuator/**").denyAll()
                            .requestMatchers("/api/v1/health").permitAll();
                    // Swagger / OpenAPI: chỉ mở khi bật qua SWAGGER_ENABLED (tắt trên production).
                    if (swaggerUiEnabled) {
                        authorize.requestMatchers(HttpMethod.GET, "/swagger-ui/**", "/swagger-ui.html").permitAll();
                    }
                    if (apiDocsEnabled) {
                        authorize.requestMatchers(HttpMethod.GET, "/v3/api-docs", "/v3/api-docs/**", "/v3/api-docs.yaml").permitAll();
                    }
                    authorize
                            // V16: endpoint nội bộ xác thực service token ngay tại controller.
                            .requestMatchers(HttpMethod.GET, "/internal/v1/notification/email/*").permitAll()
                            // GraphQL quản trị: chặn ngay tại HTTP, kể cả truy vấn introspection.
                            .requestMatchers("/api/v1/admin/graphql", "/api/v1/admin/graphql/**").hasAnyRole("ADMIN", "MERCHANT")
                            .requestMatchers(HttpMethod.GET, "/api/v1/payments/vnpay/ipn", "/api/v1/payments/vnpay/return").permitAll()
                            .requestMatchers(HttpMethod.GET, "/api/v1/auth/config").permitAll()
                            .requestMatchers(HttpMethod.POST, "/api/v1/auth/register", "/api/v1/auth/login",
                                    "/api/v1/auth/google").permitAll()
                            .requestMatchers(HttpMethod.GET, "/api/v1/analytics/trending").permitAll()
                            .requestMatchers(HttpMethod.POST, "/api/v1/analytics/views/**").hasRole("CUSTOMER")
                            .requestMatchers("/api/v1/admin/analytics").hasAnyRole("ADMIN", "MERCHANT")
                            // Catalog read-model, Drops, Certificates và ảnh upload tĩnh vẫn public.
                            .requestMatchers(HttpMethod.GET,
                                    "/uploads/**",
                                    "/api/v1/products", "/api/v1/products/**",
                                    "/api/v1/collections", "/api/v1/collections/**",
                                    "/api/v1/drops", "/api/v1/drops/**",
                                    "/api/v1/certificates", "/api/v1/certificates/**",
                                    "/api/v1/inventory/**"
                            ).permitAll()
                            .anyRequest().authenticated();
                })
                .oauth2ResourceServer(oauth2 -> oauth2
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter)));

        return http.build();
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        // DelegatingPasswordEncoder lưu cả id thuật toán ({bcrypt}...), cho phép nâng thuật toán sau này.
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    @Bean
    SecretKey jwtSecretKey(@Value("${relic.security.jwt.secret}") String rawSecret) {
        var bytes = rawSecret.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < 32) {
            throw new IllegalStateException("RELIC JWT secret must be at least 32 bytes for HS256");
        }
        return new SecretKeySpec(bytes, "HmacSHA256");
    }

    @Bean
    JwtEncoder jwtEncoder(SecretKey secretKey) {
        return NimbusJwtEncoder.withSecretKey(secretKey)
                .algorithm(MacAlgorithm.HS256)
                .build();
    }

    @Bean
    @Primary // RELIC decoder remains the default for Bearer access tokens.
    JwtDecoder jwtDecoder(
            SecretKey secretKey,
            @Value("${relic.security.jwt.issuer:relic-backend}") String issuer
    ) {
        var decoder = NimbusJwtDecoder.withSecretKey(secretKey)
                .macAlgorithm(MacAlgorithm.HS256)
                .build();
        decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(issuer));
        return decoder;
    }

    @Bean
    JwtAuthenticationConverter jwtAuthenticationConverter() {
        // Claim roles=[CUSTOMER, ADMIN] -> ROLE_CUSTOMER, ROLE_ADMIN để hasRole(...) dùng được.
        var roles = new JwtGrantedAuthoritiesConverter();
        roles.setAuthoritiesClaimName("roles");
        roles.setAuthorityPrefix("ROLE_");

        var converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(roles);
        return converter;
    }
}
