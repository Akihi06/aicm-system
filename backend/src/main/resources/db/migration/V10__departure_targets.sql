CREATE TABLE departure_targets (
    space_id CHAR(36) NOT NULL,
    user_id CHAR(36) NOT NULL,
    ended_at TIMESTAMP(3) NOT NULL,
    target_kind VARCHAR(12) NOT NULL,
    target_id CHAR(36) NOT NULL,
    label VARCHAR(120) NOT NULL,
    affected_id CHAR(36) NOT NULL,
    PRIMARY KEY(space_id,user_id,ended_at,target_kind,target_id),
    KEY idx_departure_expiration(ended_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
