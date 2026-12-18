ALTER TABLE task_executors ADD COLUMN workload INT NOT NULL DEFAULT 1;

CREATE TABLE task_stars (
  owner_id CHAR(36) NOT NULL, task_id CHAR(36) NOT NULL, starred BOOLEAN NOT NULL,
  PRIMARY KEY(owner_id,task_id),
  CONSTRAINT fk_star_owner FOREIGN KEY(owner_id) REFERENCES accounts(account_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE task_steps (
  step_id CHAR(36) PRIMARY KEY,
  private_id CHAR(36) NULL, shared_id CHAR(36) NULL,
  title VARCHAR(150) NOT NULL, done BOOLEAN NOT NULL DEFAULT FALSE,
  assignee CHAR(36) NULL, version BIGINT NOT NULL DEFAULT 0,
  created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  CONSTRAINT fk_step_private FOREIGN KEY(private_id) REFERENCES private_tasks(task_id) ON DELETE CASCADE,
  CONSTRAINT fk_step_shared FOREIGN KEY(shared_id) REFERENCES shared_tasks(task_id) ON DELETE CASCADE,
  KEY idx_step_private(private_id,created_at), KEY idx_step_shared(shared_id,created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
