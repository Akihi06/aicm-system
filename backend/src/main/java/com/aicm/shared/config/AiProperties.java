package com.aicm.shared.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "aicm.ai")
public record AiProperties(
        String baseUrl,
        String model,
        Duration connectTimeout,
        Duration readTimeout
) {
}

