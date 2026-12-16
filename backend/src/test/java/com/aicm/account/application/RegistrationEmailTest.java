package com.aicm.account.application;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.Pbkdf2PasswordEncoder;

class RegistrationEmailTest {
    private final AppsScriptSender gmail = mock(AppsScriptSender.class);
    private final JdbcTemplate db = mock(JdbcTemplate.class);

    private EmailRecoveryService service() {
        when(gmail.configured()).thenReturn(true);
        return new EmailRecoveryService(mock(AccountService.class), db, mock(JavaMailSender.class),
                mock(BrevoSender.class), gmail, Pbkdf2PasswordEncoder.defaultsForSpringSecurity_v5_8(),
                new AuthRateLimiter(), "", "", false);
    }

    @Test
    void gmailBindingCodeIsScopedToPendingUserAndAddressAndWorksOnce() {
        var mail = service();
        String email = "person@aicm.test";
        mail.sendRegistration("Person", "Person@aicm.test", "127.0.0.1");
        var code = ArgumentCaptor.forClass(String.class);
        verify(gmail).send(eq(email), eq(EmailChallenges.Purpose.BIND), code.capture());
        assertThrows(AuthenticationRateLimitException.class,
                () -> mail.sendRegistration("other", email, "127.0.0.1"));
        assertThrows(CredentialVerificationException.class,
                () -> mail.verifyRegistration("other", email, code.getValue()));
        assertThrows(CredentialVerificationException.class,
                () -> mail.verifyRegistration("person", "other@aicm.test", code.getValue()));
        mail.verifyRegistration("person", email, code.getValue());
        assertThrows(CredentialVerificationException.class,
                () -> mail.verifyRegistration("person", email, code.getValue()));
        verifyNoInteractions(db);
    }

    @Test
    void concurrentDuplicateIsReportedAsAnAccountConflict() {
        var mail = service();
        when(db.update(anyString(), eq("person@aicm.test"), eq("account")))
                .thenThrow(new DuplicateKeyException("collision"));
        assertThrows(AccountConflictException.class, () -> mail.saveVerifiedEmail("account", "person@aicm.test"));
    }
}
