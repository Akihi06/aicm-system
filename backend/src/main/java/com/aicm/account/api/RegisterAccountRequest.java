package com.aicm.account.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record RegisterAccountRequest(
        @NotBlank
        @Size(min = 4, max = 32)
        @Pattern(regexp = "^[A-Za-z0-9_]+$", message = "只能包含字母、数字和下划线")
        String username,
        @NotNull String password,
        @NotNull String passwordConfirmation,
        @Size(max = 64) String adminInviteCode
) {
}
