package com.aicm.ai;

import com.aicm.task.application.TaskException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.content.Media;
import org.springframework.ai.ollama.api.OllamaOptions;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.util.MimeTypeUtils;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DeepSeekClientTest {
    final ObjectMapper mapper = new ObjectMapper();
    final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    final DeepSeekClient api = new DeepSeekClient(mapper, jdbc, "unit-test-token", 20);
    final OllamaOptions options = OllamaOptions.builder().format(Map.of("type","object")).build();

    @Test void textAndImageUseJsonWithoutExposingKey() throws Exception {
        var text = mapper.readTree(api.payload(new Prompt("通知",options)));
        assertEquals("通知", text.at("/messages/1/content").asText());
        assertEquals("json_object", text.at("/response_format/type").asText());
        assertFalse(text.toString().contains("unit-test-token"));
        var message = UserMessage.builder().text("截图").media(new Media(MimeTypeUtils.IMAGE_PNG,
                new ByteArrayResource(new byte[]{1,2,3}))).build();
        var payload = mapper.readTree(api.payload(new Prompt(List.of(message),options)));
        assertEquals("data:image/png;base64,AQID", payload.at("/messages/1/content/0/image_url/url").asText());
        assertEquals("截图", payload.at("/messages/1/content/1/text").asText());
    }

    @Test void disabledModeNeedsNoKeyAndNeverUsesQuota() {
        var disabled = new DeepSeekClient(mapper, jdbc, "", 0);
        assertFalse(disabled.enabled());
        assertEquals("AI-DISABLED", assertThrows(TaskException.class, disabled::reserve).code());
        verifyNoInteractions(jdbc);
        assertThrows(IllegalStateException.class, () -> new DeepSeekClient(mapper, jdbc, "", 20));
    }

    @Test void noQuotaStopsBeforeHttp() {
        assertEquals("AI-DAILY-LIMIT", assertThrows(TaskException.class, api::reserve).code());
    }

    @Test void parsesCompleteResponseAndRejectsTruncation() throws Exception {
        String body = mapper.writeValueAsString(Map.of("choices",List.of(Map.of(
                "finish_reason","stop", "message",Map.of("content","{\"drafts\":[]}")))));
        assertEquals("{\"drafts\":[]}",api.readResult(200,body));
        assertThrows(java.io.IOException.class,()->api.readResult(200,body.replace("stop","length")));
        assertFalse(assertThrows(TaskException.class,()->api.readResult(401,"private-error"))
                .getMessage().contains("private-error"));
    }
}
