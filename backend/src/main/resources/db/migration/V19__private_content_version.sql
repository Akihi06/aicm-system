-- Pre-migration rows keep their version as the safe lower bound for AI suggestions.
ALTER TABLE private_tasks ADD COLUMN last_edit_version BIGINT NULL;
