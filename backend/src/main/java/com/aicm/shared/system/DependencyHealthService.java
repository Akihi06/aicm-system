package com.aicm.shared.system;

import com.aicm.shared.config.AiProperties;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

@Service
public class DependencyHealthService {

    @org.springframework.beans.factory.annotation.Autowired(required=false)
    private com.aicm.ai.DeepSeekClient cloud;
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

    private record Model(String name) {}
    private record Models(java.util.List<Model> models) {}

    private DependencyStatus aiStatus() {
        if (cloud != null && !cloud.enabled()) return new DependencyStatus("DISABLED", "云端识别未启用");
        if (cloud != null) return new DependencyStatus("CONFIGURED", "DeepSeek Flash · " + cloud.status());
        try {
            Models response = ollamaRestClient.get().uri("/api/tags").retrieve().body(Models.class);
            if (response == null || response.models() == null || response.models().stream()
                    .noneMatch(model -> aiProperties.model().equalsIgnoreCase(model.name()))) {
                return DependencyStatus.down("未找到模型 " + aiProperties.model());
            }
            return DependencyStatus.up(aiProperties.model());
        } catch (Exception exception) {
            return DependencyStatus.down("Ollama unavailable; core features remain available");
        }
    }
}

