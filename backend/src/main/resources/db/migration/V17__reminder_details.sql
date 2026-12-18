-- NULL keeps existing email recipients on the generic template.
ALTER TABLE accounts ADD COLUMN reminder_details BOOLEAN NULL;
