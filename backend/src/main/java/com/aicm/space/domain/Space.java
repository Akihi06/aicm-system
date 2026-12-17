package com.aicm.space.domain;

import java.time.Instant;

public record Space(String id, String creatorId, String name, String description,
                    SpaceStatus status, long version, Instant createdAt, Instant updatedAt,
                    String adminId, String creatorName, Instant archivedAt, String transferTarget) {
    public Space(String id, String creatorId, String name, String description, SpaceStatus status,
                 long version, Instant createdAt, Instant updatedAt) {
        this(id,creatorId,name,description,status,version,createdAt,updatedAt,creatorId,null,null,null);
    }
}
