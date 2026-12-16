package com.aicm.governance;

import com.aicm.audit.AuditLog;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class AdminBootstrap implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);
    private final JdbcTemplate jdbc;
    private final AuditLog audit;
    private final String username;

    public AdminBootstrap(JdbcTemplate jdbc, AuditLog audit,
            @Value("${aicm.governance.super-admin-username:}") String username) {
        this.jdbc = jdbc;
        this.audit = audit;
        this.username = username.strip();
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        var current = jdbc.queryForList("SELECT username FROM accounts WHERE super_admin_slot=1", String.class);
        if (!current.isEmpty()) {
            if (!username.isEmpty() && !username.equalsIgnoreCase(current.get(0))) {
                log.warn("Super administrator already assigned. Ignoring conflicting bootstrap setting.");
            }
            return;
        }
        if (username.isEmpty()) {
            log.warn("No super administrator assigned. Administrator management is unavailable.");
            return;
        }
        // A new installation may bootstrap a verified account. Upgrades must designate an existing admin.
        boolean fresh = jdbc.queryForObject(
                "SELECT COUNT(*) FROM accounts WHERE platform_role='SYSTEM_ADMIN'", Long.class) == 0;
        int changed = jdbc.update("""
                UPDATE accounts SET platform_role='SYSTEM_ADMIN', super_admin_slot=1,
                    credential_version=credential_version+1
                WHERE username=? AND status='ACTIVE' AND admin_deleted_at IS NULL
                    AND super_admin_slot IS NULL AND (platform_role='SYSTEM_ADMIN' OR ?)
                """, username, fresh);
        if (changed != 1) {
            throw new IllegalStateException("Verify AICM_SUPER_ADMIN_USERNAME and the active administrator account");
        }
        String id = jdbc.queryForObject("SELECT account_id FROM accounts WHERE super_admin_slot=1", String.class);
        audit.record(null, "SUPER_ADMIN_ASSIGNED", "ACCOUNT", id);
        log.info("Super administrator assigned");
    }
}
