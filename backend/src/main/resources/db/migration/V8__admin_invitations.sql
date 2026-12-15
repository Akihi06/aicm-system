CREATE TABLE admin_invitations (
    invitation_id CHAR(36) PRIMARY KEY,
    code_hash BINARY(32) NOT NULL UNIQUE,
    issuer_id CHAR(36) NOT NULL,
    created_at TIMESTAMP(3) NOT NULL,
    expires_at TIMESTAMP(3) NOT NULL,
    revoked_at TIMESTAMP(3) NULL,
    used_at TIMESTAMP(3) NULL,
    used_by CHAR(36) NULL UNIQUE,
    KEY idx_admin_invites_issuer (issuer_id, created_at),
    CONSTRAINT fk_admin_invites_issuer FOREIGN KEY (issuer_id) REFERENCES accounts(account_id),
    CONSTRAINT fk_admin_invites_user FOREIGN KEY (used_by) REFERENCES accounts(account_id),
    CONSTRAINT chk_admin_invites_time CHECK (expires_at > created_at),
    CONSTRAINT chk_admin_invites_usage CHECK (
        (used_at IS NULL AND used_by IS NULL) OR
        (used_at IS NOT NULL AND used_by IS NOT NULL AND revoked_at IS NULL AND used_at < expires_at)
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
