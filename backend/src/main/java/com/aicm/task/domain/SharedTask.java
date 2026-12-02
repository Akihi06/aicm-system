package com.aicm.task.domain;

import java.time.Instant;

public record SharedTask(String id, String creatorId, String spaceId, String title, String requirement,
                         Instant dueAt, ExecutionMode executionMode, ExecutionStatus overallStatus,
                         long version, Instant createdAt, Instant updatedAt) { }
