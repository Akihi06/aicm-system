CREATE TABLE spaces (
    space_id CHAR(36) NOT NULL,
    creator_id CHAR(36) NOT NULL,
    name VARCHAR(100) NOT NULL,
    description VARCHAR(1000) NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    dissolved_at TIMESTAMP(3) NULL,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP(3) NOT NULL,
    updated_at TIMESTAMP(3) NOT NULL,
    PRIMARY KEY (space_id),
    KEY idx_spaces_creator (creator_id),
    KEY idx_spaces_status (status),
    CONSTRAINT fk_spaces_creator FOREIGN KEY (creator_id) REFERENCES accounts(account_id),
    CONSTRAINT chk_spaces_status CHECK (status IN ('ACTIVE', 'DISSOLVED', 'CLOSED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE space_members (
    membership_id CHAR(36) NOT NULL,
    space_id CHAR(36) NOT NULL,
    user_id CHAR(36) NOT NULL,
    role VARCHAR(20) NOT NULL,
    joined_at TIMESTAMP(3) NOT NULL,
    ended_at TIMESTAMP(3) NULL,
    PRIMARY KEY (membership_id),
    UNIQUE KEY uk_space_members_space_user (space_id, user_id),
    KEY idx_space_members_user_active (user_id, ended_at),
    CONSTRAINT fk_space_members_space FOREIGN KEY (space_id) REFERENCES spaces(space_id),
    CONSTRAINT fk_space_members_user FOREIGN KEY (user_id) REFERENCES accounts(account_id),
    CONSTRAINT chk_space_members_role CHECK (role IN ('SPACE_ADMIN', 'MEMBER'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE space_invitations (
    invitation_id CHAR(36) NOT NULL,
    space_id CHAR(36) NOT NULL,
    inviter_id CHAR(36) NOT NULL,
    invitee_id CHAR(36) NOT NULL,
    message VARCHAR(200) NULL,
    status VARCHAR(20) NOT NULL,
    responded_at TIMESTAMP(3) NULL,
    created_at TIMESTAMP(3) NOT NULL,
    PRIMARY KEY (invitation_id),
    KEY idx_space_invitations_invitee_status (invitee_id, status),
    KEY idx_space_invitations_space_status (space_id, status),
    CONSTRAINT fk_space_invitations_space FOREIGN KEY (space_id) REFERENCES spaces(space_id),
    CONSTRAINT fk_space_invitations_inviter FOREIGN KEY (inviter_id) REFERENCES accounts(account_id),
    CONSTRAINT fk_space_invitations_invitee FOREIGN KEY (invitee_id) REFERENCES accounts(account_id),
    CONSTRAINT chk_space_invitations_status CHECK (status IN ('PENDING', 'ACCEPTED', 'REJECTED', 'CANCELLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE space_change_records (
    change_id CHAR(36) NOT NULL,
    space_id CHAR(36) NOT NULL,
    operator_id CHAR(36) NOT NULL,
    change_type VARCHAR(30) NOT NULL,
    before_json JSON NULL,
    after_json JSON NULL,
    created_at TIMESTAMP(3) NOT NULL,
    PRIMARY KEY (change_id),
    KEY idx_space_changes_space_created (space_id, created_at),
    CONSTRAINT fk_space_changes_space FOREIGN KEY (space_id) REFERENCES spaces(space_id),
    CONSTRAINT fk_space_changes_operator FOREIGN KEY (operator_id) REFERENCES accounts(account_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE shared_tasks (
    task_id CHAR(36) NOT NULL,
    creator_id CHAR(36) NOT NULL,
    space_id CHAR(36) NOT NULL,
    title VARCHAR(100) NOT NULL,
    requirement_text VARCHAR(2000) NULL,
    due_at TIMESTAMP(3) NULL,
    execution_mode VARCHAR(20) NOT NULL,
    overall_status VARCHAR(20) NOT NULL DEFAULT 'NOT_STARTED',
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP(3) NOT NULL,
    updated_at TIMESTAMP(3) NOT NULL,
    PRIMARY KEY (task_id),
    KEY idx_shared_tasks_space_due (space_id, due_at),
    KEY idx_shared_tasks_status (overall_status),
    CONSTRAINT fk_shared_tasks_space FOREIGN KEY (space_id) REFERENCES spaces(space_id),
    CONSTRAINT fk_shared_tasks_creator FOREIGN KEY (creator_id) REFERENCES accounts(account_id),
    CONSTRAINT chk_shared_tasks_mode CHECK (execution_mode IN ('SINGLE', 'MULTI')),
    CONSTRAINT chk_shared_tasks_status CHECK (overall_status IN ('NOT_STARTED', 'IN_PROGRESS', 'COMPLETED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE task_executors (
    task_id CHAR(36) NOT NULL,
    user_id CHAR(36) NOT NULL,
    execution_status VARCHAR(20) NOT NULL DEFAULT 'NOT_STARTED',
    started_at TIMESTAMP(3) NULL,
    completed_at TIMESTAMP(3) NULL,
    version BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (task_id, user_id),
    KEY idx_task_executors_user_status (user_id, execution_status),
    CONSTRAINT fk_task_executors_task FOREIGN KEY (task_id) REFERENCES shared_tasks(task_id) ON DELETE CASCADE,
    CONSTRAINT fk_task_executors_user FOREIGN KEY (user_id) REFERENCES accounts(account_id),
    CONSTRAINT chk_task_executors_status CHECK (execution_status IN ('NOT_STARTED', 'IN_PROGRESS', 'COMPLETED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE task_executor_history (
    history_id CHAR(36) NOT NULL,
    task_id CHAR(36) NOT NULL,
    user_id CHAR(36) NOT NULL,
    execution_status VARCHAR(20) NOT NULL,
    started_at TIMESTAMP(3) NULL,
    completed_at TIMESTAMP(3) NULL,
    archived_at TIMESTAMP(3) NOT NULL,
    archived_by CHAR(36) NOT NULL,
    PRIMARY KEY (history_id),
    KEY idx_task_executor_history_task (task_id, archived_at),
    CONSTRAINT fk_task_executor_history_task FOREIGN KEY (task_id) REFERENCES shared_tasks(task_id) ON DELETE CASCADE,
    CONSTRAINT fk_task_executor_history_user FOREIGN KEY (user_id) REFERENCES accounts(account_id),
    CONSTRAINT fk_task_executor_history_archiver FOREIGN KEY (archived_by) REFERENCES accounts(account_id),
    CONSTRAINT chk_task_executor_history_status CHECK (execution_status IN ('NOT_STARTED', 'IN_PROGRESS', 'COMPLETED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE task_comments (
    comment_id CHAR(36) NOT NULL,
    task_id CHAR(36) NOT NULL,
    author_id CHAR(36) NOT NULL,
    content VARCHAR(2000) NOT NULL,
    created_at TIMESTAMP(3) NOT NULL,
    PRIMARY KEY (comment_id),
    KEY idx_task_comments_task_created (task_id, created_at),
    CONSTRAINT fk_task_comments_task FOREIGN KEY (task_id) REFERENCES shared_tasks(task_id) ON DELETE CASCADE,
    CONSTRAINT fk_task_comments_author FOREIGN KEY (author_id) REFERENCES accounts(account_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE task_change_records (
    change_id CHAR(36) NOT NULL,
    task_id CHAR(36) NOT NULL,
    operator_id CHAR(36) NOT NULL,
    change_type VARCHAR(30) NOT NULL,
    before_json JSON NULL,
    after_json JSON NULL,
    created_at TIMESTAMP(3) NOT NULL,
    PRIMARY KEY (change_id),
    KEY idx_task_changes_task_created (task_id, created_at),
    CONSTRAINT fk_task_changes_task FOREIGN KEY (task_id) REFERENCES shared_tasks(task_id) ON DELETE CASCADE,
    CONSTRAINT fk_task_changes_operator FOREIGN KEY (operator_id) REFERENCES accounts(account_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE change_notifications (
    notification_id CHAR(36) NOT NULL,
    recipient_id CHAR(36) NOT NULL,
    event_id CHAR(36) NOT NULL,
    notification_state VARCHAR(20) NOT NULL DEFAULT 'UNREAD',
    read_at TIMESTAMP(3) NULL,
    target_type VARCHAR(30) NOT NULL,
    target_id CHAR(36) NOT NULL,
    payload_json JSON NOT NULL,
    created_at TIMESTAMP(3) NOT NULL,
    PRIMARY KEY (notification_id),
    UNIQUE KEY uk_notifications_event_recipient (event_id, recipient_id),
    KEY idx_notifications_recipient_state_created (recipient_id, notification_state, created_at),
    CONSTRAINT fk_notifications_recipient FOREIGN KEY (recipient_id) REFERENCES accounts(account_id),
    CONSTRAINT chk_notifications_state CHECK (notification_state IN ('UNREAD', 'READ')),
    CONSTRAINT chk_notifications_target CHECK (target_type IN ('SPACE', 'TASK', 'INVITATION'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE idempotency_records (
    user_id CHAR(36) NOT NULL,
    operation_name VARCHAR(60) NOT NULL,
    idempotency_key CHAR(36) NOT NULL,
    result_id CHAR(36) NOT NULL,
    created_at TIMESTAMP(3) NOT NULL,
    PRIMARY KEY (user_id, operation_name, idempotency_key),
    CONSTRAINT fk_idempotency_user FOREIGN KEY (user_id) REFERENCES accounts(account_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
