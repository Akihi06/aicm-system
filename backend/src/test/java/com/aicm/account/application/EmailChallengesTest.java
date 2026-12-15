package com.aicm.account.application;

import static com.aicm.account.application.EmailChallenges.Purpose.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.time.Clock;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

class EmailChallengesTest {
    private final Clock clock = mock(Clock.class);
    private final Instant start = Instant.parse("2026-12-14T00:00:00Z");
    private final EmailChallenges.Owner user = new EmailChallenges.Owner("account", 1, 0);
    private final String address = "student@aicm.test";
    private final EmailChallenges codes = new EmailChallenges(new PasswordEncoder() {
        public String encode(CharSequence value) { return value.toString(); }
        public boolean matches(CharSequence value, String hash) { return hash.contentEquals(value); }
    },clock);

    @Test void singleUseAndBoundToAddressPurposeAndAccount() {
        when(clock.instant()).thenReturn(start);
        String value = codes.issue(user, BIND, address);
        assertTrue(value.matches("[0-9]{6}"));
        assertThrows(CredentialVerificationException.class, () -> codes.consume(user, RESET, address, value));
        assertThrows(CredentialVerificationException.class, () -> codes.consume(user, BIND, "other@aicm.test", value));
        var other = new EmailChallenges.Owner("other", 1, 0);
        assertThrows(CredentialVerificationException.class, () -> codes.consume(other, BIND, address, value));
        codes.consume(user, BIND, address, value);
        assertThrows(CredentialVerificationException.class, () -> codes.consume(user, BIND, address, value));
    }

    @Test void rebindAndPasswordChangeInvalidateOutstandingCodes() {
        when(clock.instant()).thenReturn(start);
        String value = codes.issue(user, RESET, address);
        var changed = new EmailChallenges.Owner("account", 2, 0);
        var rebound = new EmailChallenges.Owner("account", 1, 1);
        assertThrows(CredentialVerificationException.class, () -> codes.consume(changed, RESET, address, value));
        assertThrows(CredentialVerificationException.class, () -> codes.consume(rebound, RESET, address, value));
    }

    @Test void expiresAndLimitsAttempts() {
        when(clock.instant()).thenReturn(start);
        String value = codes.issue(user, RESET, address);
        assertThrows(AuthenticationRateLimitException.class, () -> codes.issue(user, RESET, address));
        for(int i=0;i<5;i++) assertThrows(CredentialVerificationException.class,
                () -> codes.consume(user, RESET, address, "wrong"));
        assertThrows(CredentialVerificationException.class, () -> codes.consume(user, RESET, address, value));
        when(clock.instant()).thenReturn(start.plusSeconds(60));
        String fresh = codes.issue(user, RESET, address);
        when(clock.instant()).thenReturn(start.plusSeconds(360));
        assertThrows(CredentialVerificationException.class, () -> codes.consume(user, RESET, address, fresh));
    }
}
