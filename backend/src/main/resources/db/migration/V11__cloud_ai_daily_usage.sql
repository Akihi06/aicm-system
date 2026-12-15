CREATE TABLE cloud_ai_daily_usage (
    usage_day DATE NOT NULL PRIMARY KEY,
    attempts INT NOT NULL DEFAULT 0
) ENGINE=InnoDB;
