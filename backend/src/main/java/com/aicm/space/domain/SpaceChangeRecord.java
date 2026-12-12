package com.aicm.space.domain;

import java.time.Instant;

public record SpaceChangeRecord(
        String id, String spaceId, String operatorId, String operatorUsername,
        String changeType, String beforeJson, String afterJson, Instant createdAt
) {}
