package com.aicm.space.domain;

import java.time.Instant;

public record SpaceMember(String id, String spaceId, String userId, String username,
                          SpaceRole role, Instant joinedAt, Instant endedAt, boolean deputy) {
    public SpaceMember(String id,String spaceId,String userId,String username,SpaceRole role,Instant joinedAt,Instant endedAt) {
        this(id,spaceId,userId,username,role,joinedAt,endedAt,false);
    }
}
