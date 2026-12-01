/* ============================================================================
   V5 - Bảo mật đăng nhập: thời điểm đổi mật khẩu gần nhất
   - password_changed_at: đặt khi đặt lại / đổi mật khẩu. Token đăng nhập phát hành
     TRƯỚC thời điểm này bị từ chối (thiết bị khác phải đăng nhập lại).
   ============================================================================ */
CALL tp_add_column('users', 'password_changed_at', 'DATETIME NULL COMMENT ''Lần đổi mật khẩu gần nhất'' AFTER password_hash');
