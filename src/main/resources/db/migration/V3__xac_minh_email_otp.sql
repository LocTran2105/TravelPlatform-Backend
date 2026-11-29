/* ============================================================================
   V3 - Xác minh email bằng mã OTP (đăng ký, đổi mật khẩu)
   Thay cho database/migration_2026-11-29_email_verification.sql (chạy tay trước đây).
   Chạy lại không lỗi: máy đã chạy file tay thì file này không đổi gì.
   ============================================================================ */

-- Cờ đã xác minh email. Chỉ khi cột VỪA được thêm, tài khoản đang có mới được coi là đã xác minh
-- (để không ai bị chặn đăng nhập); DB đã có cột thì giữ nguyên trạng thái từng tài khoản.
SET @tp_had_email_verified = (SELECT COUNT(*) FROM information_schema.COLUMNS
                              WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'users'
                                AND COLUMN_NAME = 'email_verified');

CALL tp_add_column('users', 'email_verified',
    'BOOLEAN NOT NULL DEFAULT FALSE COMMENT ''Đã xác minh email (mã OTP; đăng nhập Google / đặt lại mật khẩu qua email cũng tính)'' AFTER token_expiry_date');

UPDATE users SET email_verified = TRUE WHERE @tp_had_email_verified = 0 AND id > 0;

-- Mã xác nhận gửi qua email (OTP 6 số)
CREATE TABLE IF NOT EXISTS email_verification_codes (
    id BIGINT NOT NULL AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    purpose VARCHAR(30) NOT NULL COMMENT 'REGISTER, CHANGE_PASSWORD',
    code_hash VARCHAR(255) NOT NULL COMMENT 'BCrypt của mã 6 số',
    pending_password_hash VARCHAR(255) NULL COMMENT 'CHANGE_PASSWORD: mật khẩu mới (đã băm) chờ xác nhận',
    attempts INT NOT NULL DEFAULT 0 COMMENT 'Số lần nhập sai',
    expires_at DATETIME NOT NULL,
    sent_at DATETIME NOT NULL COMMENT 'Lần gửi gần nhất (giới hạn gửi lại)',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uq_email_code_user_purpose (user_id, purpose),
    CONSTRAINT fk_email_code_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    CONSTRAINT chk_email_code_purpose CHECK (purpose IN ('REGISTER', 'CHANGE_PASSWORD'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
