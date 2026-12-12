package com.aicm.account.api;

import jakarta.validation.constraints.NotNull;

public record ChangePasswordRequest(@NotNull String oldPassword, @NotNull String newPassword,
                                    @NotNull String newPasswordConfirmation) {
}
