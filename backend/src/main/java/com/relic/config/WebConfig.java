package com.relic.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;

@Configuration
public class WebConfig implements WebMvcConfigurer {

    private final String[] allowedOrigins;
    private final Path uploadDir;

    public WebConfig(
            @Value("${relic.cors.allowed-origins:http://localhost:5173}") String[] allowedOrigins,
            @Value("${relic.uploads.dir:uploads}") String uploadDir
    ) {
        this.allowedOrigins = normalizeOrigins(allowedOrigins);
        this.uploadDir = Paths.get(uploadDir).toAbsolutePath().normalize();
    }

    // Origin chỉ gồm scheme/host/port. Bỏ dấu / cuối và khoảng trắng, không mở wildcard.
    static String[] normalizeOrigins(String[] input) {
        return java.util.Arrays.stream(input).flatMap(value -> java.util.Arrays.stream(value.split(",")))
                .map(String::trim).filter(value -> !value.isEmpty()).map(value -> {
                    var uri = java.net.URI.create(value);
                    String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(java.util.Locale.ROOT);
                    if (!(scheme.equals("http") || scheme.equals("https")) || uri.getHost() == null || uri.getUserInfo() != null
                            || uri.getRawQuery() != null || uri.getRawFragment() != null || uri.getPort() > 65535
                            || !(uri.getRawPath().isEmpty() || uri.getRawPath().equals("/")))
                        throw new IllegalArgumentException("RELIC_CORS_ALLOWED_ORIGINS phải là HTTP(S) origin cụ thể, không dùng wildcard/path");
                    int port = uri.getPort();
                    String host = uri.getHost().toLowerCase(java.util.Locale.ROOT);
                    if (host.contains(":") && !host.startsWith("[")) host = "[" + host + "]";
                    return scheme + "://" + host + ((port == -1 || (scheme.equals("http") && port == 80) || (scheme.equals("https") && port == 443)) ? "" : ":" + port);
                }).distinct().toArray(String[]::new);
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/**")
                .allowedOrigins(allowedOrigins)
                .allowedMethods("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS")
                .allowedHeaders("*");
        registry.addMapping("/uploads/**")
                .allowedOrigins(allowedOrigins)
                .allowedMethods("GET", "HEAD", "OPTIONS");
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        String location = uploadDir.toUri().toString();
        if (!location.endsWith("/")) {
            location = location + "/";
        }
        registry.addResourceHandler("/uploads/**")
                .addResourceLocations(location)
                .setCacheControl(CacheControl.maxAge(Duration.ofDays(30)).cachePublic());
    }
}

