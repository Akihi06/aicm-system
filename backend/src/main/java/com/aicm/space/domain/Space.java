package com.aicm.space.domain;

import java.time.Instant;

public record Space(String id, String creatorId, String name, String description,
                    SpaceStatus status, long version, Instant createdAt, Instant updatedAt) { }
