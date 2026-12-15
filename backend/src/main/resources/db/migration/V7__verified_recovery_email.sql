-- Existing accounts continue to use their offline recovery code until verified.
ALTER TABLE accounts ADD COLUMN recovery_email VARCHAR(254) NULL,
                     ADD COLUMN email_revision BIGINT NOT NULL DEFAULT 0;
