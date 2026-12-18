package com.aicm.task.application;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.aicm.task.domain.TaskSource;
import java.time.*;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PrivateDeadlineTest {
    private final Instant now = Instant.parse("2026-12-15T11:30:00Z");

    @Test void manualAndAiRejectOverdueBeforeInsert() {
        var repo = mock(PrivateTaskRepository.class);
        var service = new PrivateTaskService(repo, Clock.fixed(now, ZoneOffset.UTC), mock(com.aicm.audit.AuditLog.class),mock(com.aicm.task.application.ProgressLedger.class));
        for (TaskSource source : new TaskSource[]{TaskSource.MANUAL, TaskSource.AI_CONFIRMED}) {
            var ex = assertThrows(TaskException.class, () -> service.create("owner", UUID.randomUUID().toString(),
                    "作业", null, now.minusMillis(1), source));
            assertEquals("TASK-DUE-IN-PAST", ex.code());
        }
        verify(repo, never()).insert(any());
    }

    @Test void boundaryAndNoDeadlineAllowed() {
        TaskDeadline.validate(null, now);
        TaskDeadline.validate(now, now);
        TaskDeadline.validate(now.plusSeconds(1), now);
    }
}
