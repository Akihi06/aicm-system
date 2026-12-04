ALTER TABLE accounts ADD COLUMN platform_role VARCHAR(20) NOT NULL DEFAULT 'USER',
    ADD COLUMN report_restricted_until TIMESTAMP(3) NULL,
    ADD CONSTRAINT chk_accounts_platform_role CHECK (platform_role IN ('USER','SYSTEM_ADMIN'));
ALTER TABLE shared_tasks ADD COLUMN moderation_status VARCHAR(20) NOT NULL DEFAULT 'VISIBLE',
    ADD CONSTRAINT chk_shared_tasks_moderation CHECK (moderation_status IN ('VISIBLE','HIDDEN'));
ALTER TABLE task_comments ADD COLUMN moderation_status VARCHAR(20) NOT NULL DEFAULT 'VISIBLE',
    ADD CONSTRAINT chk_task_comments_moderation CHECK (moderation_status IN ('VISIBLE','HIDDEN'));

CREATE TABLE governance_reports (
    report_id CHAR(36) NOT NULL, reporter_id CHAR(36) NOT NULL, space_id CHAR(36) NOT NULL,
    target_type VARCHAR(20) NOT NULL, target_id CHAR(36) NOT NULL, category VARCHAR(30) NOT NULL,
    description_text VARCHAR(1000) NOT NULL, expected_action VARCHAR(30) NOT NULL,
    priority VARCHAR(10) NOT NULL, priority_reason VARCHAR(300) NOT NULL, evidence_snapshot_json JSON NOT NULL,
    evidence_attachment LONGBLOB NULL, evidence_media_type VARCHAR(50) NULL,
    report_status VARCHAR(20) NOT NULL DEFAULT 'PENDING', reviewer_id CHAR(36) NULL,
    review_reason VARCHAR(1000) NULL, actual_action VARCHAR(30) NULL, target_state_at_review VARCHAR(30) NULL,
    malicious_report BOOLEAN NOT NULL DEFAULT FALSE, reviewed_at TIMESTAMP(3) NULL,
    created_at TIMESTAMP(3) NOT NULL, updated_at TIMESTAMP(3) NOT NULL,
    PRIMARY KEY(report_id), KEY idx_reports_status_priority(report_status,priority,created_at),
    KEY idx_reports_reporter(reporter_id,created_at), KEY idx_reports_target(target_type,target_id,report_status),
    CONSTRAINT fk_reports_reporter FOREIGN KEY(reporter_id) REFERENCES accounts(account_id),
    CONSTRAINT fk_reports_space FOREIGN KEY(space_id) REFERENCES spaces(space_id),
    CONSTRAINT fk_reports_reviewer FOREIGN KEY(reviewer_id) REFERENCES accounts(account_id),
    CONSTRAINT chk_reports_target_type CHECK(target_type IN ('SPACE','MEMBER','TASK','COMMENT')),
    CONSTRAINT chk_reports_priority CHECK(priority IN ('NORMAL','URGENT')),
    CONSTRAINT chk_reports_status CHECK(report_status IN ('PENDING','REJECTED','APPROVED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE moderation_actions (
    action_id CHAR(36) NOT NULL, report_id CHAR(36) NOT NULL, affected_user_id CHAR(36) NULL,
    action_type VARCHAR(30) NOT NULL, action_status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    pre_state_json JSON NOT NULL, result_text VARCHAR(1000) NOT NULL, created_at TIMESTAMP(3) NOT NULL, updated_at TIMESTAMP(3) NOT NULL,
    PRIMARY KEY(action_id), UNIQUE KEY uk_action_report(report_id), KEY idx_actions_affected(affected_user_id,created_at),
    CONSTRAINT fk_actions_report FOREIGN KEY(report_id) REFERENCES governance_reports(report_id),
    CONSTRAINT fk_actions_affected FOREIGN KEY(affected_user_id) REFERENCES accounts(account_id),
    CONSTRAINT chk_action_status CHECK(action_status IN ('ACTIVE','ADJUSTED','REVOKED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE member_platform_restrictions (
    restriction_id CHAR(36) NOT NULL, space_id CHAR(36) NOT NULL, user_id CHAR(36) NOT NULL,
    action_id CHAR(36) NOT NULL, active BOOLEAN NOT NULL DEFAULT TRUE, created_at TIMESTAMP(3) NOT NULL, revoked_at TIMESTAMP(3) NULL,
    PRIMARY KEY(restriction_id), UNIQUE KEY uk_active_member_restriction(space_id,user_id,active),
    CONSTRAINT fk_member_restriction_space FOREIGN KEY(space_id) REFERENCES spaces(space_id),
    CONSTRAINT fk_member_restriction_user FOREIGN KEY(user_id) REFERENCES accounts(account_id),
    CONSTRAINT fk_member_restriction_action FOREIGN KEY(action_id) REFERENCES moderation_actions(action_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE governance_appeals (
    appeal_id CHAR(36) NOT NULL, action_id CHAR(36) NOT NULL, appellant_id CHAR(36) NOT NULL,
    reason_text VARCHAR(1000) NOT NULL, attachment LONGBLOB NULL, attachment_media_type VARCHAR(50) NULL,
    appeal_status VARCHAR(20) NOT NULL DEFAULT 'PENDING', reviewer_id CHAR(36) NULL,
    review_reason VARCHAR(1000) NULL, recovery_result VARCHAR(1000) NULL, reviewed_at TIMESTAMP(3) NULL,
    created_at TIMESTAMP(3) NOT NULL, updated_at TIMESTAMP(3) NOT NULL,
    PRIMARY KEY(appeal_id), UNIQUE KEY uk_appeal_action(action_id), KEY idx_appeals_status_created(appeal_status,created_at),
    CONSTRAINT fk_appeals_action FOREIGN KEY(action_id) REFERENCES moderation_actions(action_id),
    CONSTRAINT fk_appeals_appellant FOREIGN KEY(appellant_id) REFERENCES accounts(account_id),
    CONSTRAINT fk_appeals_reviewer FOREIGN KEY(reviewer_id) REFERENCES accounts(account_id),
    CONSTRAINT chk_appeal_status CHECK(appeal_status IN ('PENDING','UPHELD','ADJUSTED','REVOKED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE governance_audit_log (
    audit_id CHAR(36) NOT NULL, operator_id CHAR(36) NOT NULL, operation_type VARCHAR(40) NOT NULL,
    target_type VARCHAR(30) NOT NULL, target_id CHAR(36) NOT NULL, reason_text VARCHAR(1000) NOT NULL,
    result_json JSON NOT NULL, created_at TIMESTAMP(3) NOT NULL,
    PRIMARY KEY(audit_id), KEY idx_governance_audit_operator(operator_id,created_at),
    CONSTRAINT fk_governance_audit_operator FOREIGN KEY(operator_id) REFERENCES accounts(account_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE platform_notifications (
    notification_id CHAR(36) NOT NULL, recipient_id CHAR(36) NOT NULL, notification_type VARCHAR(30) NOT NULL,
    target_id CHAR(36) NOT NULL, message_text VARCHAR(1000) NOT NULL, read_at TIMESTAMP(3) NULL, created_at TIMESTAMP(3) NOT NULL,
    PRIMARY KEY(notification_id), KEY idx_platform_notifications_recipient(recipient_id,read_at,created_at),
    CONSTRAINT fk_platform_notifications_recipient FOREIGN KEY(recipient_id) REFERENCES accounts(account_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
