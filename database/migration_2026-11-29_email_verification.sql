/* =====================================================================
   MIGRATION 2026-11-29: xác minh email bằng mã OTP (đăng ký, đổi mật khẩu)
   Chạy MỘT LẦN trên database đang có dữ liệu (travel_platform_db).
   Cài mới từ travel_platform_db_merged.sql thì KHÔNG cần chạy file này.
   ===================================================================== */
USE travel_platform_db;

-- 1. Cờ đã xác minh email. Tài khoản đang có được coi là đã xác minh
--    để không ai bị chặn đăng nhập sau khi cập nhật.
ALTER TABLE users
    ADD COLUMN email_verified BOOLEAN NOT NULL DEFAULT FALSE
        COMMENT 'Đã xác minh email (mã OTP; đăng nhập Google / đặt lại mật khẩu qua email cũng tính)'
        AFTER token_expiry_date;

-- WHERE theo khóa chính để chạy được cả khi MySQL Workbench bật "Safe Updates" (Error 1175)
UPDATE users SET email_verified = TRUE WHERE id > 0;

-- 2. Mã xác nhận gửi qua email (OTP 6 số)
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
