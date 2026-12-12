package com.aicm.account.api;

import java.io.Serializable;

public record AccountPrincipal(
        String id,
        String username,
        long credentialVersion
) implements Serializable {
}
