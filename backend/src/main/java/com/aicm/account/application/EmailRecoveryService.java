package com.aicm.account.application;

import com.aicm.notification.ReminderDigest;

import com.aicm.account.application.EmailChallenges.Owner;
import com.aicm.account.application.EmailChallenges.Purpose;
import jakarta.annotation.PreDestroy;
import java.time.Clock;
import java.util.Locale;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EmailRecoveryService {
    private final AccountService accounts;
    private final JdbcTemplate jdbc;
    private final JavaMailSender sender;
    private final BrevoSender brevo;
    private final AppsScriptSender gmail;
    private final String from;
    private final boolean enabled;
    private final boolean demo;
    private final EmailChallenges codes;
    private final AuthRateLimiter limiter;
    private final ThreadPoolExecutor queue = new ThreadPoolExecutor(1, 1, 30, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(32));

    public EmailRecoveryService(AccountService accounts, JdbcTemplate jdbc, JavaMailSender sender, BrevoSender brevo,
            AppsScriptSender gmail, PasswordEncoder encoder, AuthRateLimiter limiter, @Value("${spring.mail.host:}") String host,
            @Value("${aicm.mail.from:}") String from, @Value("${aicm.mail.demo:false}") boolean demo) {
        this.accounts = accounts;
        this.jdbc = jdbc;
        this.sender = sender;
        this.from = from;
        this.brevo = brevo;
        this.gmail = gmail;
        this.enabled = (!demo && gmail.configured()) ||
                (!from.isBlank() && (!host.isBlank() || (!demo && brevo.configured())));
        this.demo = demo;
        this.codes = new EmailChallenges(encoder, Clock.systemUTC());
        this.limiter = limiter;
    }

    @Value("${AICM_REMINDER_RELAY:false}")
    private boolean reminderRelay;

    @Value("${AICM_PUBLIC_URL:${RENDER_EXTERNAL_URL:}}")
    private String publicUrl;

    public boolean canRemind() {
        return enabled && (demo || !gmail.configured() || reminderRelay);
    }
    public void sendReminder(String to, ReminderDigest digest) {
        if(!canRemind() || (demo && !to.endsWith("@aicm.test"))) return;
        if(!demo && gmail.configured()) {
            gmail.send(to,Purpose.REMINDER,"000000",digest.items().isEmpty()?null:digest);
            return;
        }
        SimpleMailMessage mail = new SimpleMailMessage();
        mail.setFrom(from);
        mail.setTo(to);
        mail.setSubject("AICM 事项提醒");
        mail.setText(digest.text(publicUrl));
        if(!demo && brevo.configured()) brevo.send(mail);
        else sender.send(mail);
    }

    public boolean enabled() { return enabled; }
    public record Status(boolean enabled, boolean demo, String maskedEmail) {}
    private record Address(Owner owner, String email) {}
    private Address address(String username, boolean lock) {
        return jdbc.query("""
                SELECT account_id, credential_version, email_revision, recovery_email
                FROM accounts WHERE username=? AND status='ACTIVE'
                """ + (lock ? " FOR UPDATE" : ""),
                (rs, n) -> new Address(new Owner(rs.getString(1), rs.getLong(2), rs.getLong(3)), rs.getString(4)),
                username.trim().toLowerCase(Locale.ROOT)).stream().findFirst().orElseThrow(EmailChallenges::invalid);
    }

    public Status status(String username) {
        String email = address(username, false).email();
        String mask = email == null ? "" : email.charAt(0) + "***" + email.substring(email.indexOf('@'));
        return new Status(enabled, demo, mask);
    }

    private void checkEnabled() {
        if (!enabled) throw new CredentialVerificationException("邮件服务未配置，请使用恢复码");
    }

    private void send(Address target, Purpose purpose, String email) {
        if (demo && !email.endsWith("@aicm.test")) {
            throw new CredentialVerificationException("演示环境仅支持 @aicm.test 测试地址");
        }
        String action = purpose == Purpose.BIND ? "绑定邮箱" : "重置密码";
        SimpleMailMessage mail = new SimpleMailMessage();
        mail.setFrom(from);
        mail.setTo(email);
        mail.setSubject("AICM " + action + "验证码");
        String code = codes.issue(target.owner(), purpose, email);
        mail.setText("你正在" + action + "。验证码为 " + code + "，5 分钟内有效，仅限使用一次。请勿转发。");
        try {
            if (!demo && gmail.configured()) gmail.send(email, purpose, code);
            else if (!demo && brevo.configured()) brevo.send(mail);
            else sender.send(mail);
        } catch (MailException ex) {
            throw new CredentialVerificationException(purpose == Purpose.RESET
                    ? "邮件投递失败，请稍后重试或使用恢复码" : "验证码发送失败，请稍后重试");
        }
    }

    // Registration is also a binding email, but its owner can never match an existing account UUID.
    private static Owner registrationOwner(String username, String email) {
        return new Owner("register:" + username.toLowerCase(Locale.ROOT) + ":" + email, 0, 0);
    }

    public void sendRegistration(String username, String email, String ip) {
        checkEnabled();
        limiter.check("REGISTER_EMAIL", "", ip);
        limiter.failure("REGISTER_EMAIL", "", ip);
        String normalized = email.toLowerCase(Locale.ROOT);
        send(new Address(registrationOwner(username, normalized), normalized), Purpose.BIND, normalized);
    }

    void verifyRegistration(String username, String email, String code) {
        checkEnabled();
        codes.consume(registrationOwner(username, email), Purpose.BIND, email, code);
    }

    public void sendBinding(String username, String password, String email, String ip) {
        checkEnabled();
        limiter.check("BIND", username, ip);
        Address target = address(username, false);
        try {
            var verified = accounts.authenticate(username, password);
            if (verified.credentialVersion() != target.owner().version()) throw EmailChallenges.invalid();
        } catch (AuthenticationFailedException ex) {
            limiter.failure("BIND", username, ip);
            throw new CredentialVerificationException("当前密码不正确");
        }
        limiter.success("BIND", username, ip);
        send(target, Purpose.BIND, newBindingAddress(target, email));
    }

    private static String newBindingAddress(Address target, String email) {
        String normalized = email.toLowerCase(Locale.ROOT);
        if (normalized.equalsIgnoreCase(target.email())) {
            throw new AccountConflictException("新邮箱不能与当前绑定的邮箱相同，请输入其他邮箱");
        }
        return normalized;
    }

    @Transactional
    public Status bind(String username, String email, String code) {
        Address target = address(username, true);
        String normalized = newBindingAddress(target, email);
        codes.consume(target.owner(), Purpose.BIND, normalized, code);
        saveVerifiedEmail(target.owner().id(), normalized);
        return status(username);
    }

    void saveVerifiedEmail(String accountId, String email) {
        // Check mixed-case legacy data even on case-sensitive databases. The index covers races.
        if (Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM accounts WHERE LOWER(recovery_email)=? AND account_id<>?)",
                Boolean.class, email, accountId))) throw emailConflict();
        try {
            int rows = jdbc.update("UPDATE accounts SET recovery_email=?,email_revision=email_revision+1 WHERE account_id=?",
                    email, accountId);
            if (rows != 1) throw EmailChallenges.invalid();
        } catch (DuplicateKeyException ex) {
            throw emailConflict();
        }
    }

    private static AccountConflictException emailConflict() {
        return new AccountConflictException("该邮箱已绑定其他账号，请更换邮箱或找回原账号密码");
    }

    public void requestReset(String username, String ip) {
        checkEnabled();
        // Apply the same source limit and return the same response for unknown or unbound accounts.
        limiter.check("SEND_EMAIL", "", ip);
        limiter.failure("SEND_EMAIL", "", ip);
        try {
            queue.execute(() -> {
                try {
                    Address target = address(username, false);
                    if (target.email() != null) send(target, Purpose.RESET, target.email());
                } catch (CredentialVerificationException | AuthenticationRateLimitException ignored) {
                    // Do not expose account membership, addresses, codes or SMTP diagnostics.
                }
            });
        } catch (RejectedExecutionException ex) {
            throw new AuthenticationRateLimitException("发送请求较多，请稍后重试");
        }
    }

    @Transactional
    public CredentialChangeResult reset(String username, String code, String password, String confirmation) {
        AccountService.validatePassword(password, confirmation);
        Address target = address(username, true);
        if (target.email() == null) throw EmailChallenges.invalid();
        codes.consume(target.owner(), Purpose.RESET, target.email(), code);
        return accounts.resetVerifiedEmail(target.owner().id(), target.owner().version(), password, confirmation);
    }

    @PreDestroy
    void shutdown() {
        queue.shutdownNow();
    }
}
