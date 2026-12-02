package com.aicm.task.domain;

import java.time.Instant;

public record TaskComment(String id, String taskId, String authorId, String authorUsername,
                          String content, Instant createdAt) { }
