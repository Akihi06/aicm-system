package com.aicm.audit;

import com.aicm.shared.trace.TraceContext;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Records identifiers only. Never serialize request bodies, usernames, passwords or model input. */
@Component
public class AuditLog {
    private final JdbcTemplate jdbc;
    public AuditLog(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public void record(String actor, String action, String type, String target) {
        write(actor, action, type, target, "SUCCESS");
    }

    public void loginFailed() { write(null, "LOGIN", "ACCOUNT", null, "DENIED"); }

    private void write(String actor, String action, String type, String target, String outcome) {
        jdbc.update("""
                INSERT INTO audit_events(event_id,operator_id,operation_type,target_type,target_id,outcome,trace_id)
                VALUES(?,?,?,?,?,?,?)
                """, UUID.randomUUID().toString(), actor, action, type, target, outcome, TraceContext.current());
    }
}
