package com.aicm.task.domain;

import java.time.Instant;

public record TaskExecutor(String taskId, String userId, String username, ExecutionStatus status,
                           Instant startedAt, Instant completedAt, long version) { }
