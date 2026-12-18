package com.aicm.shared;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

class OpenApiContractTest {
    @Test
    void collaborationContractIsValidYamlAndContainsImplementedRoutes() throws Exception {
        Path contract=Path.of("..","docs","openapi","openapi.yaml");
        try(InputStream input=Files.newInputStream(contract)){
            @SuppressWarnings("unchecked")
            Map<String,Object> document=(Map<String,Object>)new Yaml().load(input);
            assertThat(document).containsKeys("openapi","paths","components");
            @SuppressWarnings("unchecked")
            Map<String,Object> paths=(Map<String,Object>)document.get("paths");
            assertThat(paths).containsKeys(
                    "/spaces/{spaceId}/sync",
                    "/spaces/{spaceId}/members/{memberId}/deputy",
                    "/spaces/{spaceId}/takeover",
                    "/governance/admin/takeovers",
                    "/governance/admin/takeovers/{spaceId}/{requestId}",
                    "/notifications/settings",
                    "/tasks/{taskId}/steps", "/tasks/{taskId}/steps/{id}",
                    "/private-tasks/{taskId}/steps", "/private-tasks/{taskId}/steps/{id}",
                    "/my-tasks/{taskId}/star", "/my-tasks/stars/import",
                    "/my-tasks/page", "/notifications/unread-count", "/governance/admin/audit", "/ai/requests/{id}",
                    "/spaces/{spaceId}/impact", "/spaces/{spaceId}/transfer", "/spaces/{spaceId}/archive",
                    "/spaces", "/tasks", "/notifications", "/spaces/{spaceId}/changes",
                    "/private-tasks", "/my-tasks", "/ai/extract/text", "/ai/extract/image",
                    "/ai/suggestions/image", "/governance/reports", "/governance/appeals",
                    "/governance/admin/accounts", "/governance/admin/accounts/{id}",
                    "/governance/admin/invitations", "/governance/admin/invitations/{id}");
        }
    }
}
