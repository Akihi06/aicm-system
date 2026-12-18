package com.aicm.account.application;

import com.aicm.account.domain.Account;
import com.aicm.account.domain.AccountRepository;
import com.aicm.account.domain.AccountStatus;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AccountService {
    private static final int MIN_PASSWORD_LENGTH = 15;
    private static final int MAX_PASSWORD_LENGTH = 64;
    private static final Set<String> COMMON_PASSWORDS = Set.of(
            "12345678", "123456789", "1234567890", "123456789012345",
            "00000000", "11111111", "password", "password1", "password123", "qwertyui", "qwerty123",
            "abcd1234", "abc12345", "a1234567", "admin123", "passwordpassword", "qwertyuiopasdfg", "111111111111111"
    );

    private final AccountRepository accountRepository;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;
    private final SecureRandom secureRandom;
    private final String dummyPasswordHash;

    @Autowired
    public AccountService(AccountRepository accountRepository, PasswordEncoder passwordEncoder) {
        this(accountRepository, passwordEncoder, Clock.systemUTC(), new SecureRandom());
    }

    AccountService(AccountRepository accountRepository, PasswordEncoder passwordEncoder, Clock clock,
                   SecureRandom secureRandom) {
        this.accountRepository = accountRepository;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
        this.secureRandom = secureRandom;
        this.dummyPasswordHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    @Transactional
    public RegistrationResult register(String username, String password, String passwordConfirmation) {
        String normalizedUsername = normalizeUsername(username);
        validatePassword(password, passwordConfirmation);
        if (accountRepository.existsByUsername(normalizedUsername)) {
            throw new AccountConflictException("账号已被使用");
        }
        String recoveryCode = newRecoveryCode();
        Account account = new Account(UUID.randomUUID().toString(), normalizedUsername,
                passwordEncoder.encode(password), passwordEncoder.encode(recoveryCode), 0,
                AccountStatus.ACTIVE, Instant.now(clock));
        try {
            accountRepository.save(account);
        } catch (DataIntegrityViolationException exception) {
            throw new AccountConflictException("账号已被使用");
        }
        return new RegistrationResult(account, recoveryCode);
    }

    @Transactional(readOnly = true)
    public Account authenticate(String username, String password) {
        var account = accountRepository.findByUsername(normalizeUsername(username));
        String passwordHash = account.map(Account::passwordHash).orElse(dummyPasswordHash);
        boolean passwordMatches = passwordEncoder.matches(password, passwordHash);
        if (account.isEmpty() || !passwordMatches || account.get().status() != AccountStatus.ACTIVE) {
            throw new AuthenticationFailedException();
        }
        return account.get();
    }

    @Transactional
    public CredentialChangeResult changePassword(String accountId, String oldPassword, String newPassword,
                                                  String newPasswordConfirmation) {
        Account account = activeAccount(accountId);
        if (!passwordEncoder.matches(oldPassword, account.passwordHash())) {
            throw new CredentialVerificationException("原密码不正确");
        }
        validatePassword(newPassword, newPasswordConfirmation);
        if (passwordEncoder.matches(newPassword, account.passwordHash())) {
            throw new PasswordPolicyException("新密码不能与原密码相同");
        }
        return replaceCredentials(account, newPassword);
    }

    @Transactional
    public CredentialChangeResult resetPassword(String username, String recoveryCode, String newPassword,
                                                 String newPasswordConfirmation) {
        validatePassword(newPassword, newPasswordConfirmation);
        var account = accountRepository.findByUsername(normalizeUsername(username));
        String recoveryHash = account.map(Account::recoveryCodeHash).orElse(dummyPasswordHash);
        boolean recoveryMatches = passwordEncoder.matches(normalizeRecoveryCode(recoveryCode), recoveryHash);
        if (account.isEmpty() || !recoveryMatches || account.get().status() != AccountStatus.ACTIVE) {
            throw new RecoveryFailedException();
        }
        return replaceCredentials(account.get(), newPassword);
    }

    @Transactional(readOnly = true)
    public boolean isCredentialVersionCurrent(String accountId, long credentialVersion) {
        return accountRepository.findById(accountId)
                .filter(account -> account.status() == AccountStatus.ACTIVE)
                .map(account -> account.credentialVersion() == credentialVersion)
                .orElse(false);
    }

    // Called only after EmailRecoveryService has consumed a matching challenge under the account lock.
    CredentialChangeResult resetVerifiedEmail(String accountId, long version, String password, String confirmation) {
        validatePassword(password, confirmation);
        Account account = activeAccount(accountId);
        if (account.credentialVersion() != version) throw new CredentialUpdateConflictException();
        return replaceCredentials(account, password);
    }

    private CredentialChangeResult replaceCredentials(Account account, String newPassword) {
        String recoveryCode = newRecoveryCode();
        boolean updated = accountRepository.updateCredentials(account.id(), account.credentialVersion(),
                passwordEncoder.encode(newPassword), passwordEncoder.encode(recoveryCode));
        if (!updated) {
            throw new CredentialUpdateConflictException();
        }
        return new CredentialChangeResult(recoveryCode);
    }

    private Account activeAccount(String accountId) {
        return accountRepository.findById(accountId)
                .filter(account -> account.status() == AccountStatus.ACTIVE)
                .orElseThrow(AuthenticationFailedException::new);
    }

    private static String normalizeUsername(String username) {
        return username.trim().toLowerCase(Locale.ROOT);
    }

    private static String normalizeRecoveryCode(String recoveryCode) {
        return recoveryCode.replace(" ", "").replace("-", "").toLowerCase(Locale.ROOT);
    }

    static void validatePassword(String password, String confirmation) {
        if (!password.equals(confirmation)) {
            throw new PasswordPolicyException("两次输入的密码不一致");
        }
        int length = password.codePointCount(0, password.length());
        if (length < MIN_PASSWORD_LENGTH || length > MAX_PASSWORD_LENGTH) {
            throw new PasswordPolicyException("密码长度必须为 " + MIN_PASSWORD_LENGTH + " 至 " + MAX_PASSWORD_LENGTH + " 个字符");
        }
        if (password.isBlank() || COMMON_PASSWORDS.contains(password.toLowerCase(Locale.ROOT))) {
            throw new PasswordPolicyException("密码过于常见，请更换后重试");
        }
    }

    private String newRecoveryCode() {
        byte[] bytes = new byte[16];
        secureRandom.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }
}
