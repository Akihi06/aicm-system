package com.aicm.space.domain;

import java.time.Instant;

public record SpaceMember(String id, String spaceId, String userId, String username,
                          SpaceRole role, Instant joinedAt, Instant endedAt) { }
