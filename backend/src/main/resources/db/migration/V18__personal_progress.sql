ALTER TABLE private_tasks ADD COLUMN progress_mode VARCHAR(12) NOT NULL DEFAULT 'MANUAL';
ALTER TABLE task_executors ADD COLUMN progress_mode VARCHAR(12) NOT NULL DEFAULT 'MANUAL';

CREATE TABLE progress_events (
    event_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    private_id CHAR(36) NULL,
    shared_id CHAR(36) NULL,
    user_id CHAR(36) NOT NULL,
    actor_id CHAR(36) NOT NULL,
    old_mode VARCHAR(12) NOT NULL,
    new_mode VARCHAR(12) NOT NULL,
    old_percent INT NULL,
    new_percent INT NULL,
    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    CONSTRAINT progress_private_fk FOREIGN KEY (private_id) REFERENCES private_tasks(task_id) ON DELETE CASCADE,
    CONSTRAINT progress_shared_fk FOREIGN KEY (shared_id) REFERENCES shared_tasks(task_id) ON DELETE CASCADE,
    KEY progress_private_user (private_id,user_id,event_id),
    KEY progress_shared_user (shared_id,user_id,event_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
