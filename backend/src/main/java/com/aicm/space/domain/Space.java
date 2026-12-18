package com.aicm.space.domain;

import java.time.Instant;

public record Space(String id, String creatorId, String name, String description,
                    SpaceStatus status, long version, Instant createdAt, Instant updatedAt,
                    String adminId, String creatorName, Instant archivedAt, String transferTarget,boolean deputy) {
    public Space(String id,String creatorId,String name,String description,SpaceStatus status,long version,Instant createdAt,
                 Instant updatedAt,String adminId,String creatorName,Instant archivedAt,String transferTarget) {
        this(id,creatorId,name,description,status,version,createdAt,updatedAt,adminId,creatorName,archivedAt,transferTarget,false);
    }
    public Space(String id, String creatorId, String name, String description, SpaceStatus status,
                 long version, Instant createdAt, Instant updatedAt) {
        this(id,creatorId,name,description,status,version,createdAt,updatedAt,creatorId,null,null,null);
    }
}
