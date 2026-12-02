package com.aicm.space.domain;

import java.time.Instant;

public record SpaceInvitation(String id, String spaceId, String spaceName, String inviterId,
                              String inviteeId, String inviteeUsername, String message,
                              InvitationStatus status, Instant respondedAt, Instant createdAt) { }
