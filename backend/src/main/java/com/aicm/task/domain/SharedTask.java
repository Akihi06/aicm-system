package com.aicm.task.domain;

import java.time.Instant;

public record SharedTask(String id, String creatorId, String spaceId, String title, String requirement,
                         Instant dueAt, ExecutionMode executionMode, ExecutionStatus overallStatus,
                         long version, Instant createdAt, Instant updatedAt, long lastEditVersion) {
    public SharedTask(String id, String creatorId, String spaceId, String title, String requirement,
                         Instant dueAt, ExecutionMode executionMode, ExecutionStatus overallStatus,
                         long version, Instant createdAt, Instant updatedAt) {
        this(id,creatorId,spaceId,title,requirement,dueAt,executionMode,overallStatus,version,createdAt,updatedAt,version);
    }
}
