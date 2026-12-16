-- NULL is allowed for legacy accounts and users who choose to bind later.
CREATE UNIQUE INDEX uk_accounts_recovery_email ON accounts (recovery_email);
