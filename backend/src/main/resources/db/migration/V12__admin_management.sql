-- TiDB resolves dependencies between columns and indexes in separate DDL statements.
ALTER TABLE accounts ADD COLUMN super_admin_slot TINYINT NULL;
ALTER TABLE accounts ADD COLUMN admin_deleted_at TIMESTAMP(3) NULL;
CREATE UNIQUE INDEX uk_super_admin_slot ON accounts (super_admin_slot);
ALTER TABLE accounts ADD CONSTRAINT chk_super_admin_slot CHECK (
    super_admin_slot IS NULL OR (super_admin_slot=1 AND platform_role='SYSTEM_ADMIN' AND status='ACTIVE')
);
ALTER TABLE accounts ADD CONSTRAINT chk_deleted_admin CHECK (
    admin_deleted_at IS NULL OR (platform_role='SYSTEM_ADMIN' AND status='DISABLED')
);
