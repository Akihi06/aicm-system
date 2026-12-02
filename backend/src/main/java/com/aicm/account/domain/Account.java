package com.aicm.account.domain;

import java.time.Instant;

public record Account(
        String id,
        String username,
        String passwordHash,
        String recoveryCodeHash,
        long credentialVersion,
        AccountStatus status,
        Instant createdAt
) {
}
