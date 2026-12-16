package com.aicm.governance;

import com.aicm.audit.AuditLog;

import com.aicm.account.application.AccountService;
import com.aicm.account.application.RegistrationResult;
import com.aicm.task.application.TaskException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminInvitationService {
    private final AuditLog auditLog;
    private final JdbcTemplate jdbc;
    private final AccountService accounts;
    private final GovernanceService governance;
    private final SecureRandom random = new SecureRandom();

    public AdminInvitationService(JdbcTemplate jdbc, AccountService accounts, GovernanceService governance, AuditLog auditLog) {
        this.auditLog = auditLog;
        this.jdbc = jdbc;
        this.accounts = accounts;
        this.governance = governance;
    }

    public record Issued(String id, String code, Instant expiresAt) {}
    public record Entry(String id, Instant createdAt, Instant expiresAt, String status,
                        String username, Instant usedAt) {}

    @Transactional
    public Issued issue(String issuer) {
        governance.requireSuperAdmin(issuer);
        byte[] bytes = new byte[18];
        random.nextBytes(bytes);
        String code = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        String id = UUID.randomUUID().toString();
        jdbc.update("""
                INSERT INTO admin_invitations(invitation_id,code_hash,issuer_id,created_at,expires_at)
                VALUES (?,?,?,CURRENT_TIMESTAMP(3),CURRENT_TIMESTAMP(3) + INTERVAL 24 HOUR)
                """, id, digest(code), issuer);
        Instant expiry = jdbc.queryForObject("SELECT expires_at FROM admin_invitations WHERE invitation_id=?",
                (rs, n) -> rs.getTimestamp(1).toInstant(), id);
        auditLog.record(issuer, "ADMIN_INVITE_ISSUED", "INVITATION", id);
        return new Issued(id, code, expiry);
    }

    @Transactional(readOnly = true)
    public List<Entry> list(String issuer) {
        governance.requireSuperAdmin(issuer);
        return jdbc.query("""
                SELECT i.invitation_id,i.created_at,i.expires_at,a.username,i.used_at,
                       CASE WHEN i.used_at IS NOT NULL THEN 'USED'
                            WHEN i.revoked_at IS NOT NULL THEN 'REVOKED'
                            WHEN i.expires_at <= CURRENT_TIMESTAMP(3) THEN 'EXPIRED'
                            ELSE 'ACTIVE' END AS state
                FROM admin_invitations i LEFT JOIN accounts a ON a.account_id=i.used_by
                WHERE i.issuer_id=? ORDER BY i.created_at DESC,i.invitation_id
                """, (rs, n) -> new Entry(rs.getString("invitation_id"), rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("expires_at").toInstant(), rs.getString("state"), rs.getString("username"),
                rs.getTimestamp("used_at") == null ? null : rs.getTimestamp("used_at").toInstant()), issuer);
    }

    @Transactional
    public void revoke(String issuer, UUID id) {
        governance.requireSuperAdmin(issuer);
        int count = jdbc.update("""
                UPDATE admin_invitations SET revoked_at=CURRENT_TIMESTAMP(3)
                WHERE invitation_id=? AND issuer_id=? AND used_at IS NULL AND revoked_at IS NULL
                  AND expires_at>CURRENT_TIMESTAMP(3)
                """, id.toString(), issuer);
        if (count != 1) throw new TaskException("ADMIN-INVITE-CONFLICT", HttpStatus.CONFLICT,
                "邀请已失效或不属于你，请刷新记录。");
        auditLog.record(issuer, "ADMIN_INVITE_REVOKED", "INVITATION", id.toString());
    }

    @Transactional
    public RegistrationResult register(String username, String password, String confirmation, String code) {
        String token = code.strip();
        if (!token.matches("[A-Za-z0-9_-]{24}")) throw invalid();
        byte[] hash = digest(token);
        // Lock the matching invitation before creating an account. A failed registration rolls back both.
        var ids = jdbc.queryForList("""
                SELECT invitation_id FROM admin_invitations
                WHERE code_hash=? AND used_at IS NULL AND revoked_at IS NULL
                  AND expires_at>CURRENT_TIMESTAMP(3) FOR UPDATE
                """, String.class, hash);
        if (ids.isEmpty()) throw invalid();
        RegistrationResult result = accounts.register(username, password, confirmation);
        String user = result.account().id();
        int consumed = jdbc.update("""
                UPDATE admin_invitations i JOIN accounts a ON a.account_id=i.issuer_id
                SET i.used_by=?,i.used_at=CURRENT_TIMESTAMP(3)
                WHERE i.invitation_id=? AND i.used_at IS NULL AND i.revoked_at IS NULL
                  AND i.expires_at>CURRENT_TIMESTAMP(3) AND a.super_admin_slot=1 AND a.platform_role='SYSTEM_ADMIN' AND a.status='ACTIVE'
                """, user, ids.get(0));
        if (consumed != 1) throw invalid();
        if (jdbc.update("UPDATE accounts SET platform_role='SYSTEM_ADMIN' WHERE account_id=? AND platform_role='USER'",
                user) != 1) throw new IllegalStateException("Admin registration failed");
        auditLog.record(user, "ADMIN_INVITE_ACCEPTED", "INVITATION", ids.get(0));
        return result;
    }

    private static TaskException invalid() {
        return new TaskException("ADMIN-INVITE-INVALID", HttpStatus.BAD_REQUEST,
                "管理员邀请码无效或已失效，请核对或向超级管理员索取新码。");
    }

    private static byte[] digest(String code) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(code.getBytes(StandardCharsets.US_ASCII));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
