/* ============================================================================
   V4 - Quản lý người dùng: lý do khóa tài khoản
   - locked_reason: lý do admin ghi khi khóa (hiện cho người bị khóa khi đăng nhập)
   - locked_at / locked_by: lúc khóa, admin nào khóa. Mở khóa thì xóa 3 cột này;
     lịch sử đầy đủ vẫn nằm ở partner_audit_logs (entity_type = 'USER').
   ============================================================================ */
CALL tp_add_column('users', 'locked_reason', 'VARCHAR(500) NULL COMMENT ''Lý do khóa tài khoản'' AFTER status');
CALL tp_add_column('users', 'locked_at', 'DATETIME NULL AFTER locked_reason');
CALL tp_add_column('users', 'locked_by', 'BIGINT NULL AFTER locked_at');
CALL tp_add_fk('users', 'fk_users_locked_by', 'CONSTRAINT fk_users_locked_by FOREIGN KEY (locked_by) REFERENCES users(id) ON DELETE SET NULL');
