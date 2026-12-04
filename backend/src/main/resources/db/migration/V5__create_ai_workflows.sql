CREATE TABLE ai_inputs (
    input_id CHAR(36) NOT NULL,
    owner_id CHAR(36) NOT NULL,
    input_type VARCHAR(10) NOT NULL,
    original_text LONGTEXT NULL,
    original_image LONGBLOB NULL,
    image_media_type VARCHAR(50) NULL,
    source_message_date DATE NULL,
    created_at TIMESTAMP(3) NOT NULL,
    expires_at TIMESTAMP(3) NOT NULL,
    PRIMARY KEY (input_id),
    KEY idx_ai_inputs_owner_created (owner_id, created_at),
    CONSTRAINT fk_ai_inputs_owner FOREIGN KEY (owner_id) REFERENCES accounts(account_id),
    CONSTRAINT chk_ai_inputs_type CHECK (input_type IN ('TEXT','IMAGE'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE ai_drafts (
    draft_id CHAR(36) NOT NULL,
    input_id CHAR(36) NOT NULL,
    owner_id CHAR(36) NOT NULL,
    title VARCHAR(100) NULL,
    requirement_text VARCHAR(2000) NULL,
    due_at TIMESTAMP(3) NULL,
    person_hints_json JSON NOT NULL,
    uncertain_fields_json JSON NOT NULL,
    evidence_json JSON NOT NULL,
    draft_status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    formal_task_id CHAR(36) NULL,
    formal_task_type VARCHAR(10) NULL,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP(3) NOT NULL,
    updated_at TIMESTAMP(3) NOT NULL,
    PRIMARY KEY (draft_id),
    KEY idx_ai_drafts_owner_status (owner_id, draft_status, created_at),
    CONSTRAINT fk_ai_drafts_input FOREIGN KEY (input_id) REFERENCES ai_inputs(input_id),
    CONSTRAINT fk_ai_drafts_owner FOREIGN KEY (owner_id) REFERENCES accounts(account_id),
    CONSTRAINT chk_ai_drafts_status CHECK (draft_status IN ('PENDING','CREATED','DELETED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE ai_suggestions (
    suggestion_id CHAR(36) NOT NULL,
    input_id CHAR(36) NOT NULL,
    owner_id CHAR(36) NOT NULL,
    target_task_id CHAR(36) NOT NULL,
    target_task_type VARCHAR(10) NOT NULL,
    base_version BIGINT NOT NULL,
    proposed_title VARCHAR(100) NULL,
    proposed_requirement VARCHAR(2000) NULL,
    proposed_due_at TIMESTAMP(3) NULL,
    changed_fields_json JSON NOT NULL,
    evidence_json JSON NOT NULL,
    suggestion_status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP(3) NOT NULL,
    updated_at TIMESTAMP(3) NOT NULL,
    PRIMARY KEY (suggestion_id),
    KEY idx_ai_suggestions_owner_status (owner_id, suggestion_status, created_at),
    CONSTRAINT fk_ai_suggestions_input FOREIGN KEY (input_id) REFERENCES ai_inputs(input_id),
    CONSTRAINT fk_ai_suggestions_owner FOREIGN KEY (owner_id) REFERENCES accounts(account_id),
    CONSTRAINT chk_ai_suggestions_type CHECK (target_task_type IN ('PRIVATE','SHARED')),
    CONSTRAINT chk_ai_suggestions_status CHECK (suggestion_status IN ('PENDING','APPLIED','DISCARDED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE ai_confirmation_batches (
    batch_id CHAR(36) NOT NULL,
    owner_id CHAR(36) NOT NULL,
    request_key CHAR(36) NOT NULL,
    draft_ids_json JSON NOT NULL,
    result_json JSON NOT NULL,
    created_at TIMESTAMP(3) NOT NULL,
    PRIMARY KEY (batch_id),
    UNIQUE KEY uk_ai_confirmation_request (owner_id, request_key),
    CONSTRAINT fk_ai_confirmation_owner FOREIGN KEY (owner_id) REFERENCES accounts(account_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
