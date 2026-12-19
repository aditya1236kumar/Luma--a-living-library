package com.luma.config;

import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebConfig implements WebMvcConfigurer {
    private final List<String> origins;

    public WebConfig(@Value("${luma.cors.allowed-origins}") List<String> origins) {
        if (origins.stream().anyMatch(origin -> origin.contains("*") || !origin.matches("https?://[^/\\s]+"))) {
            throw new IllegalArgumentException("CORS requires explicit origins");
        }
        this.origins = origins;
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        if (!origins.isEmpty()) {
            registry.addMapping("/api/**")
                    .allowedOrigins(origins.toArray(String[]::new))
                    .allowCredentials(true)
                    .allowedHeaders("Content-Type", "X-CSRF-TOKEN")
                    .allowedMethods("GET", "HEAD", "POST", "PUT", "PATCH", "DELETE");
        }
    }
}
