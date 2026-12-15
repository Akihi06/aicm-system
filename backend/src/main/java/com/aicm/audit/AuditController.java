package com.aicm.audit;

import com.aicm.account.api.AccountPrincipal;
import com.aicm.governance.GovernanceService;
import com.aicm.shared.api.ApiResponse;
import com.aicm.shared.trace.TraceContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
public class AuditController {
    private final JdbcTemplate jdbc;
    private final GovernanceService governance;
    public AuditController(JdbcTemplate jdbc, GovernanceService governance) {
        this.jdbc = jdbc;
        this.governance = governance;
    }

    @GetMapping("/api/v1/governance/admin/audit")
    ApiResponse<?> recent(@AuthenticationPrincipal AccountPrincipal admin,
                          @RequestParam(defaultValue="") String trace) {
        governance.requireAdmin(admin.id());
        var records = jdbc.queryForList("""
            SELECT e.operation_type,e.target_type,e.outcome,e.created_at,e.trace_id,u.username
            FROM (
                SELECT operator_id,operation_type,target_type,outcome,created_at,trace_id FROM audit_events
                UNION ALL
                SELECT operator_id,operation_type,target_type,'SUCCESS',created_at,trace_id FROM governance_audit_log
            ) e LEFT JOIN accounts u ON u.account_id=e.operator_id
            WHERE (?='' OR e.trace_id=?) ORDER BY e.created_at DESC LIMIT 50
            """, trace.trim(), trace.trim());
        return ApiResponse.success(records, TraceContext.current());
    }
}
