-- Keep creator_id immutable. The active SPACE_ADMIN membership owns the space.
ALTER TABLE spaces ADD COLUMN archived_at TIMESTAMP(3) NULL;
ALTER TABLE spaces ADD COLUMN transfer_target CHAR(36) NULL;
ALTER TABLE private_tasks ADD COLUMN resume_percent TINYINT UNSIGNED NOT NULL DEFAULT 0;
-- Legacy in-progress assignments have no measured percentage.
ALTER TABLE task_executors ADD COLUMN progress_percent TINYINT UNSIGNED NULL;
ALTER TABLE task_executors ADD COLUMN resume_percent TINYINT UNSIGNED NULL DEFAULT 0;
ALTER TABLE task_executor_history ADD COLUMN progress_percent TINYINT UNSIGNED NULL;
