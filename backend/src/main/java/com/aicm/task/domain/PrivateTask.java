package com.aicm.task.domain;

import java.time.Instant;

public record PrivateTask(
        String id,
        String ownerId,
        String title,
        String requirement,
        Instant dueAt,
        int progressPercent,
        ExecutionStatus status,
        TaskSource source,
        long version,
        Instant createdAt,
        Instant updatedAt
) { }
