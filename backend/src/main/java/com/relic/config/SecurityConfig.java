package com.relic.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                // REST API chưa dùng cookie/session cho authentication nên CSRF tạm tắt.
                // Khi Identity module triển khai thật, cần đánh giá lại theo cơ chế token/cookie cuối cùng.
                .csrf(AbstractHttpConfigurer::disable)
                .cors(cors -> {
                })
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers("/api/v1/health").permitAll()
                        // Catalog read-model là public. Mutation vẫn bị chặn cho tới khi có RBAC thật.
                        .requestMatchers(HttpMethod.GET,
                                "/api/v1/products", "/api/v1/products/**",
                                "/api/v1/collections", "/api/v1/collections/**"
                        ).permitAll()
                        .anyRequest().authenticated());

        return http.build();
    }
}
