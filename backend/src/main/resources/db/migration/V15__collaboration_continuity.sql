ALTER TABLE space_members ADD COLUMN deputy BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE shared_tasks ADD COLUMN last_edit_version BIGINT NULL;
ALTER TABLE task_executors ADD COLUMN suspended BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE task_comments ADD COLUMN reply_to CHAR(36) NULL;
ALTER TABLE accounts ADD COLUMN reminder_hours INT NOT NULL DEFAULT 24;
ALTER TABLE accounts ADD COLUMN reminder_email BOOLEAN NOT NULL DEFAULT FALSE;
CREATE TABLE space_takeovers (
  request_id CHAR(36) PRIMARY KEY, space_id CHAR(36) NOT NULL, owner_id CHAR(36) NOT NULL,
  applicant CHAR(36) NOT NULL, applicant_membership CHAR(36) NOT NULL,
  reason VARCHAR(500) NOT NULL, created_at TIMESTAMP(3) NOT NULL, review_after TIMESTAMP(3) NOT NULL,
  state VARCHAR(20) NOT NULL, reviewer CHAR(36), decision_reason VARCHAR(500), decided_at TIMESTAMP(3) NULL,
  KEY idx_transfer_state(space_id,state)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE takeover_opinions (
  request_id CHAR(36) NOT NULL, membership_id CHAR(36) NOT NULL, support BOOLEAN NOT NULL,
  note VARCHAR(300) NOT NULL, PRIMARY KEY(request_id,membership_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE TABLE deadline_alerts (
  notification_id CHAR(36) PRIMARY KEY, recipient_id CHAR(36) NOT NULL, task_id CHAR(36) NOT NULL,
  origin VARCHAR(10) NOT NULL, due_at TIMESTAMP(3) NOT NULL, overdue BOOLEAN NOT NULL,
  created_at TIMESTAMP(3) NOT NULL, read_at TIMESTAMP(3) NULL,
  UNIQUE KEY uk_deadline_once(recipient_id,task_id,due_at,overdue)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
CREATE INDEX idx_login_activity ON audit_events(operator_id,operation_type,created_at);
