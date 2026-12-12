package com.aicm.notification.domain;

import java.time.Instant;

public record Notification(String id, String recipientId, String eventId, String state,
                           Instant readAt, String targetType, String targetId,
                           String payloadJson, Instant createdAt) { }
