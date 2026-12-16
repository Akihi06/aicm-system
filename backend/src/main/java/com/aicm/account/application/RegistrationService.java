package com.aicm.account.application;

import com.aicm.governance.AdminInvitationService;
import java.util.Locale;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RegistrationService {
    private final AccountService accounts;
    private final AdminInvitationService invitations;
    private final EmailRecoveryService mail;

    public RegistrationService(AccountService accounts, AdminInvitationService invitations, EmailRecoveryService mail) {
        this.accounts = accounts;
        this.invitations = invitations;
        this.mail = mail;
    }

    // A failed binding must not leave behind an account or spend an administrator invitation.
    @Transactional
    public RegistrationResult register(String username, String password, String confirmation, String invitation,
                                       String email, String code) {
        if ((email == null) != (code == null)) {
            throw new CredentialVerificationException("请填写邮箱和验证码，或选择稍后绑定邮箱");
        }
        if (email != null) {
            AccountService.validatePassword(password, confirmation);
            email = email.toLowerCase(Locale.ROOT);
            mail.verifyRegistration(username, email, code);
        }
        RegistrationResult result = invitation == null
                ? accounts.register(username, password, confirmation)
                : invitations.register(username, password, confirmation, invitation);
        if (email != null) mail.saveVerifiedEmail(result.account().id(), email);
        return result;
    }
}
