-- A date supplied without a clock is distinct from an explicit time.
-- Drafts store one or the other. Tasks keep the day and an indexed reminder boundary.
ALTER TABLE ai_drafts ADD COLUMN due_date DATE NULL;
ALTER TABLE ai_suggestions ADD COLUMN due_date DATE NULL;
ALTER TABLE private_tasks ADD COLUMN due_date DATE NULL;
ALTER TABLE shared_tasks ADD COLUMN due_date DATE NULL;
