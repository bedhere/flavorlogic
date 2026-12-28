SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.columns
    WHERE table_schema=DATABASE() AND table_name='sys_user' AND column_name='deleted_at'),
    'SELECT 1','ALTER TABLE sys_user ADD COLUMN deleted_at DATETIME NULL');
PREPARE archive_column FROM @ddl;
EXECUTE archive_column;
DEALLOCATE PREPARE archive_column;
