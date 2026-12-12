package com.aicm.account.application;

import com.aicm.account.domain.Account;

public record RegistrationResult(Account account, String recoveryCode) {
}
