package com.aicm.account.api;

import com.aicm.account.application.RegistrationResult;

public record RegisterAccountResponse(AccountView account, String recoveryCode, String recoveryCodeNotice) {
    static RegisterAccountResponse from(RegistrationResult result) {
        return new RegisterAccountResponse(AccountView.from(result.account()), result.recoveryCode(),
                "恢复码仅显示一次，请立即复制并离线保管");
    }
}
