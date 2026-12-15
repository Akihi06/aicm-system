ALTER TABLE governance_audit_log ADD COLUMN trace_id CHAR(36) NULL, ADD INDEX idx_review_trace(trace_id);
CREATE TABLE audit_events (
    event_id CHAR(36) PRIMARY KEY,
    operator_id CHAR(36) NULL,
    operation_type VARCHAR(64) NOT NULL,
    target_type VARCHAR(32) NOT NULL,
    target_id CHAR(36) NULL,
    outcome VARCHAR(16) NOT NULL,
    trace_id CHAR(36) NOT NULL,
    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    KEY idx_audit_recent(created_at, event_id),
    KEY idx_audit_trace(trace_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
ALTER TABLE ai_inputs ADD INDEX idx_input_expiry(expires_at);
ALTER TABLE governance_reports ADD COLUMN redacted_at TIMESTAMP(3) NULL,
    ADD INDEX idx_report_retention(redacted_at, reviewed_at);
