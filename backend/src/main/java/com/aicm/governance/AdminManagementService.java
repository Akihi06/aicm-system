package com.aicm.governance;

import com.aicm.audit.AuditLog;
import com.aicm.task.application.TaskException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminManagementService {
    private final JdbcTemplate jdbc;
    private final GovernanceService governance;
    private final AuditLog audit;

    public AdminManagementService(JdbcTemplate jdbc, GovernanceService governance, AuditLog audit) {
        this.jdbc = jdbc;
        this.governance = governance;
        this.audit = audit;
    }

    public record Entry(String id, String username, boolean superAdmin, String status, Instant createdAt) {}

    public List<Entry> list(String actor) {
        governance.requireSuperAdmin(actor);
        return jdbc.query("""
                SELECT account_id, username, super_admin_slot, status, created_at FROM accounts
                WHERE platform_role='SYSTEM_ADMIN' AND admin_deleted_at IS NULL
                ORDER BY super_admin_slot DESC, created_at, username
                """, (rs, row) -> new Entry(rs.getString("account_id"), rs.getString("username"),
                rs.getInt("super_admin_slot") == 1, rs.getString("status"), rs.getTimestamp("created_at").toInstant()));
    }

    @Transactional
    public void setEnabled(String actor, UUID target, boolean enabled) {
        checkTarget(actor, target);
        int changed = jdbc.update("""
                UPDATE accounts SET status=?, credential_version=credential_version+1
                WHERE account_id=? AND platform_role='SYSTEM_ADMIN' AND super_admin_slot IS NULL
                  AND admin_deleted_at IS NULL AND status=?
                """, enabled ? "ACTIVE" : "DISABLED", target.toString(), enabled ? "DISABLED" : "ACTIVE");
        recordChange(actor, target, changed, enabled ? "ADMIN_ENABLED" : "ADMIN_DISABLED");
    }

    @Transactional
    public void delete(String actor, UUID target) {
        checkTarget(actor, target);
        // Keep the identity for historical reviews, appeals and audit events. No path reactivates a deleted account.
        int changed = jdbc.update("""
                UPDATE accounts SET status='DISABLED', admin_deleted_at=CURRENT_TIMESTAMP(3),
                    credential_version=credential_version+1
                WHERE account_id=? AND platform_role='SYSTEM_ADMIN' AND super_admin_slot IS NULL
                  AND admin_deleted_at IS NULL
                """, target.toString());
        recordChange(actor, target, changed, "ADMIN_DELETED");
    }

    private void checkTarget(String actor, UUID target) {
        governance.requireSuperAdmin(actor);
        if (actor.equalsIgnoreCase(target.toString())) {
            throw new TaskException("ADMIN-SELF", HttpStatus.FORBIDDEN, "不能修改自己的管理员状态");
        }
    }

    private void recordChange(String actor, UUID target, int changed, String operation) {
        if (changed != 1) {
            throw new TaskException("ADMIN-CONFLICT", HttpStatus.CONFLICT, "管理员不存在或状态已变化，请刷新列表");
        }
        audit.record(actor, operation, "ACCOUNT", target.toString());
    }
}
