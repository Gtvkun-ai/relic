package com.relic.config;

import graphql.analysis.MaxQueryComplexityInstrumentation;
import graphql.analysis.MaxQueryDepthInstrumentation;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Giới hạn cây truy vấn và số field/alias để tránh truy vấn quản trị quá nặng. */
@Configuration(proxyBeanMethods = false)
public class GraphqlLimitsConfig {
    @Bean
    MaxQueryDepthInstrumentation graphqlDepthLimit() {
        return new MaxQueryDepthInstrumentation(8);
    }

    @Bean
    MaxQueryComplexityInstrumentation graphqlComplexityLimit() {
        return new MaxQueryComplexityInstrumentation(100);
    }
}
