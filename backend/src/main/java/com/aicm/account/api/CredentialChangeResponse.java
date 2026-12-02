package com.aicm.account.api;

import com.aicm.account.application.CredentialChangeResult;

public record CredentialChangeResponse(String recoveryCode, String recoveryCodeNotice) {
    static CredentialChangeResponse from(CredentialChangeResult result) {
        return new CredentialChangeResponse(result.recoveryCode(),
                "旧恢复码已失效；新恢复码仅显示一次，请立即复制并离线保管");
    }
}
