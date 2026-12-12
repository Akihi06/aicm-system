package com.aicm.account.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record ResetPasswordRequest(@NotBlank String username, @NotBlank String recoveryCode,
                                   @NotNull String newPassword, @NotNull String newPasswordConfirmation) {
}
