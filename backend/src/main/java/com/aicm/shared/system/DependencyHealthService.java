package com.aicm.shared.system;

import com.aicm.shared.config.AiProperties;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

@Service
public class DependencyHealthService {

    private final JdbcTemplate jdbcTemplate;
    private final RestClient ollamaRestClient;
    private final AiProperties aiProperties;

    public DependencyHealthService(
            JdbcTemplate jdbcTemplate,
            RestClient ollamaRestClient,
            AiProperties aiProperties
    ) {
        this.jdbcTemplate = jdbcTemplate;
        this.ollamaRestClient = ollamaRestClient;
        this.aiProperties = aiProperties;
    }

    public SystemStatus currentStatus() {
        return new SystemStatus(
                DependencyStatus.up("aicm-server"),
                databaseStatus(),
                aiStatus()
        );
    }

    private DependencyStatus databaseStatus() {
        try {
            Integer result = jdbcTemplate.queryForObject("SELECT 1", Integer.class);
            return Integer.valueOf(1).equals(result)
                    ? DependencyStatus.up("MySQL")
                    : DependencyStatus.down("unexpected probe result");
        } catch (Exception exception) {
            return DependencyStatus.down("database unavailable");
        }
    }

    private DependencyStatus aiStatus() {
        try {
            ollamaRestClient.get().uri("/api/tags").retrieve().toBodilessEntity();
            return DependencyStatus.up(aiProperties.model());
        } catch (Exception exception) {
            return DependencyStatus.down("Ollama unavailable; core features remain available");
        }
    }
}

