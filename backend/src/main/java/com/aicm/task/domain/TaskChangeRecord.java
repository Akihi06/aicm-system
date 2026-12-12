package com.aicm.task.domain;

import java.time.Instant;

public record TaskChangeRecord(String id, String taskId, String operatorId, String operatorUsername,
                               String changeType, String beforeJson, String afterJson, Instant createdAt) { }
