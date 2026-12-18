package com.aicm.account.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.aicm.account.domain.Account;
import com.aicm.account.domain.AccountRepository;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

class AccountServiceTest {
    private InMemoryAccountRepository repository;
    private AccountService service;
    private static final String PASSWORD = "correct horse battery staple";

    @BeforeEach
    void setUp() {
        repository = new InMemoryAccountRepository();
        service = new AccountService(repository, new BCryptPasswordEncoder(4),
                Clock.fixed(Instant.parse("2026-11-28T00:00:00Z"), ZoneOffset.UTC), new SecureRandom());
    }

    @Test
    void registersWithNormalizedUsernameAndOneTimeRecoveryCode() {
        RegistrationResult result = service.register(" Akihi06 ", PASSWORD, PASSWORD);
        assertThat(result.account().username()).isEqualTo("akihi06");
        assertThat(result.recoveryCode()).matches("[0-9a-f]{32}");
        assertThat(result.account().passwordHash()).doesNotContain(PASSWORD);
        assertThat(service.authenticate("AKIHI06", PASSWORD).id()).isEqualTo(result.account().id());
    }

    @Test
    void rejectsMismatchedOrShortPassword() {
        assertThatThrownBy(() -> service.register("akihi06", PASSWORD, "different password"))
                .isInstanceOf(PasswordPolicyException.class).hasMessage("两次输入的密码不一致");
        assertThatThrownBy(() -> service.register("akihi06", "short12", "short12"))
                .isInstanceOf(PasswordPolicyException.class).hasMessage("密码长度必须为 15 至 64 个字符");
    }

    @Test
    void acceptsFifteenCharactersForRegistrationChangeAndRecovery() {
        RegistrationResult result = service.register("akihi06", "Lake.526.autumn", "Lake.526.autumn");
        CredentialChangeResult updated = service.changePassword(result.account().id(), "Lake.526.autumn",
                "Tree.627.summer", "Tree.627.summer");
        service.resetPassword("akihi06", updated.recoveryCode(), "Boat.728.spring", "Boat.728.spring");
        assertThat(service.authenticate("akihi06", "Boat.728.spring").id()).isEqualTo(result.account().id());
    }

    @Test
    void rejectsCommonBlankAndOverlongPasswords() {
        for (String password : new String[]{"12345678", "PassWord", "        ", "a".repeat(65), "Lake.526.autum"}) {
            assertThatThrownBy(() -> service.register("akihi06", password, password))
                    .isInstanceOf(PasswordPolicyException.class);
        }
        AccountService.validatePassword("xY".repeat(32), "xY".repeat(32));
    }

    @Test
    void rotatesPasswordRecoveryCodeAndCredentialVersion() {
        RegistrationResult registered = service.register("akihi06", PASSWORD, PASSWORD);
        CredentialChangeResult changed = service.changePassword(registered.account().id(), PASSWORD,
                "a completely different password", "a completely different password");
        assertThat(changed.recoveryCode()).isNotEqualTo(registered.recoveryCode());
        assertThat(service.isCredentialVersionCurrent(registered.account().id(), 0)).isFalse();
        assertThat(service.authenticate("akihi06", "a completely different password")).isNotNull();
    }

    @Test
    void recoveryCodeCanOnlyBeConsumedOnce() {
        RegistrationResult registered = service.register("akihi06", PASSWORD, PASSWORD);
        service.resetPassword("akihi06", registered.recoveryCode(),
                "a completely different password", "a completely different password");
        assertThatThrownBy(() -> service.resetPassword("akihi06", registered.recoveryCode(),
                "another password that is long enough", "another password that is long enough"))
                .isInstanceOf(RecoveryFailedException.class).hasMessage("账号或恢复码无效");
    }

    private static final class InMemoryAccountRepository implements AccountRepository {
        private final Map<String, Account> byUsername = new HashMap<>();

        @Override public Optional<Account> findByUsername(String username) { return Optional.ofNullable(byUsername.get(username)); }
        @Override public Optional<Account> findById(String id) { return byUsername.values().stream().filter(a -> a.id().equals(id)).findFirst(); }
        @Override public boolean existsByUsername(String username) { return byUsername.containsKey(username); }
        @Override public void save(Account account) { byUsername.put(account.username(), account); }
        @Override public boolean updateCredentials(String id, long version, String passwordHash, String recoveryHash) {
            var found = findById(id);
            if (found.isEmpty() || found.get().credentialVersion() != version) return false;
            Account old = found.get();
            byUsername.put(old.username(), new Account(old.id(), old.username(), passwordHash, recoveryHash,
                    version + 1, old.status(), old.createdAt()));
            return true;
        }
    }
}
