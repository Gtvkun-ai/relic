package com.relic.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

@Configuration
public class GoogleJwtConfig {
    @Bean("googleIdTokenDecoder")
    JwtDecoder googleIdTokenDecoder() {
        // No network at startup; keys are downloaded and cached by Nimbus on first validation.
        var decoder = NimbusJwtDecoder.withJwkSetUri("https://www.googleapis.com/oauth2/v3/certs")
                .build();
        decoder.setJwtValidator(JwtValidators.createDefault());
        return decoder;
    }
}
