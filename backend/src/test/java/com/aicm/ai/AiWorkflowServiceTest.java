package com.aicm.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.aicm.ai.AiModels.SuggestionView;
import com.aicm.ai.AiModels.UpdateCandidate;
import com.aicm.space.application.CollaborationService;
import com.aicm.task.application.PrivateTaskService;
import com.aicm.task.domain.ExecutionStatus;
import com.aicm.task.domain.PrivateTask;
import com.aicm.task.domain.TaskSource;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class AiWorkflowServiceTest {
    @Mock AiWorkflowRepository repository;
    @Mock AiParseService parser;
    @Mock PrivateTaskService privateTasks;
    @Mock CollaborationService collaboration;

    @Test
    void imageUpdatePersistsInputAndCreatesSuggestionWithoutChangingTask() {
        Instant now = Instant.parse("2026-12-12T10:00:00Z");
        Clock clock = Clock.fixed(now, ZoneOffset.UTC);
        ObjectMapper json = new ObjectMapper().findAndRegisterModules();
        AiWorkflowService service = new AiWorkflowService(repository, parser, privateTasks, collaboration, json, clock, org.mockito.Mockito.mock(com.aicm.audit.AuditLog.class));
        PrivateTask task = new PrivateTask("t1", "u1", "原标题", "原要求", null, 0,
                ExecutionStatus.NOT_STARTED, TaskSource.MANUAL, 3, now, now);
        byte[] image = new byte[]{1, 2, 3};
        LocalDate sourceDate = LocalDate.of(2026, 12, 12);
        when(privateTasks.get("u1", "t1")).thenReturn(task);
        when(parser.parseUpdateImage(eq(image), eq("image/png"), eq(sourceDate), anyString()))
                .thenReturn(new UpdateCandidate(List.of("title"), "新标题", null, null,
                        Map.of("title", "标题改为新标题"), true, null));
        when(repository.findSuggestion(eq("u1"), anyString())).thenAnswer(invocation -> {
            String id = invocation.getArgument(1);
            return Optional.of(new SuggestionView(id, "input-1", "t1", "PRIVATE", 3,
                    "新标题", null, null, List.of("title"), Map.of("title", "标题改为新标题"),
                    "PENDING", 0, now, now, null));
        });

        var result = service.suggestUpdateImage("u1", "PRIVATE", "t1", image, "image/png", sourceDate);

        assertThat(result.success()).isTrue();
        assertThat(result.suggestion().proposedTitle()).isEqualTo("新标题");
        verify(repository).insertInput(anyString(), eq("u1"), eq("IMAGE"), eq(null), eq(image),
                eq("image/png"), eq(sourceDate), eq(now), eq(now.plusSeconds(7 * 24 * 3600)));
        verify(repository).insertSuggestion(anyString(), anyString(), eq("u1"), eq("t1"), eq("PRIVATE"),
                eq(3L), eq("新标题"), eq(null), eq(null), anyString(), anyString(), eq(now));
    }
}
