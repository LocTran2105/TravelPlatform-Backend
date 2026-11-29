/* ============================================================================
   V2 - Đồng bộ các thay đổi gần đây + thủ tục hỗ trợ migration
   ----------------------------------------------------------------------------
   DB đang dùng được Flyway đánh dấu phiên bản 1 (= database/travel_platform_db_merged.sql
   tại thời điểm bật Flyway). File này bù các khối cuối của file gộp cho máy nào chưa chạy:
   posts.trip_id, bản chụp lịch trình trong bài, notifications, trip_stays, tuyển kiểm duyệt viên.

   QUY TẮC: mọi migration phải CHẠY LẠI KHÔNG LỖI (idempotent), vì DB cài mới từ file gộp
   đã có sẵn các thay đổi này nhưng Flyway vẫn chạy V2, V3... một lần.
   - Bảng mới:      CREATE TABLE IF NOT EXISTS ...
   - Cột mới:       CALL tp_add_column('bang', 'cot', 'KIEU ... [AFTER cot_khac]');
   - Index mới:     CALL tp_add_index('bang', 'ten_index', 'KEY ten_index (cot)');
   - Khóa ngoại:    CALL tp_add_fk('bang', 'ten_fk', 'CONSTRAINT ten_fk FOREIGN KEY (...) REFERENCES ...');
   - Sửa cột:       CALL tp_modify_column('bang', 'cot', 'KIEU MOI ...');
   ============================================================================ */

DROP PROCEDURE IF EXISTS tp_add_column;
DROP PROCEDURE IF EXISTS tp_modify_column;
DROP PROCEDURE IF EXISTS tp_add_index;
DROP PROCEDURE IF EXISTS tp_add_fk;
DROP PROCEDURE IF EXISTS tp_exec;

DELIMITER $$

CREATE PROCEDURE tp_exec(IN p_sql TEXT)
BEGIN
    SET @tp_sql = p_sql;
    PREPARE tp_stmt FROM @tp_sql;
    EXECUTE tp_stmt;
    DEALLOCATE PREPARE tp_stmt;
END$$

CREATE PROCEDURE tp_add_column(IN p_table VARCHAR(64), IN p_column VARCHAR(64), IN p_definition TEXT)
BEGIN
    IF NOT EXISTS (SELECT 1 FROM information_schema.COLUMNS
                   WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = p_table AND COLUMN_NAME = p_column) THEN
        CALL tp_exec(CONCAT('ALTER TABLE `', p_table, '` ADD COLUMN `', p_column, '` ', p_definition));
    END IF;
END$$

CREATE PROCEDURE tp_modify_column(IN p_table VARCHAR(64), IN p_column VARCHAR(64), IN p_definition TEXT)
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.COLUMNS
               WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = p_table AND COLUMN_NAME = p_column) THEN
        CALL tp_exec(CONCAT('ALTER TABLE `', p_table, '` MODIFY COLUMN `', p_column, '` ', p_definition));
    END IF;
END$$

CREATE PROCEDURE tp_add_index(IN p_table VARCHAR(64), IN p_index VARCHAR(64), IN p_definition TEXT)
BEGIN
    IF NOT EXISTS (SELECT 1 FROM information_schema.STATISTICS
                   WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = p_table AND INDEX_NAME = p_index) THEN
        CALL tp_exec(CONCAT('ALTER TABLE `', p_table, '` ADD ', p_definition));
    END IF;
END$$

CREATE PROCEDURE tp_add_fk(IN p_table VARCHAR(64), IN p_fk VARCHAR(64), IN p_definition TEXT)
BEGIN
    IF NOT EXISTS (SELECT 1 FROM information_schema.TABLE_CONSTRAINTS
                   WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = p_table
                     AND CONSTRAINT_NAME = p_fk AND CONSTRAINT_TYPE = 'FOREIGN KEY') THEN
        CALL tp_exec(CONCAT('ALTER TABLE `', p_table, '` ADD ', p_definition));
    END IF;
END$$

DELIMITER ;

/* ----- Thông báo ----- */
CREATE TABLE IF NOT EXISTS notifications (
                                             id            BIGINT       NOT NULL AUTO_INCREMENT,
                                             recipient_id  BIGINT       NOT NULL,
                                             actor_id      BIGINT       NULL,
                                             type          VARCHAR(30)  NOT NULL,
    target_type   VARCHAR(30)  NULL,
    target_id     BIGINT       NULL,
    link          VARCHAR(255) NULL,
    message       VARCHAR(500) NULL,
    actor_count   INT          NOT NULL DEFAULT 1,
    is_read       TINYINT(1)   NOT NULL DEFAULT 0,
    dedupe_key    VARCHAR(120) NULL,
    created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    event_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    -- Chống trùng / gộp theo từng người nhận (NULL không bị ràng buộc)
    UNIQUE KEY uk_notifications_recipient_dedupe (recipient_id, dedupe_key),
    KEY idx_notifications_recipient_event (recipient_id, event_at, id),
    KEY idx_notifications_recipient_unread (recipient_id, is_read),
    KEY idx_notifications_cleanup (is_read, event_at),
    CONSTRAINT fk_notifications_recipient FOREIGN KEY (recipient_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_notifications_actor FOREIGN KEY (actor_id) REFERENCES users (id) ON DELETE SET NULL
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

/* ----- POSTS <-> TRIPS: gắn lịch trình vào bài viết ----- */
CALL tp_add_column('posts', 'trip_id', 'BIGINT NULL AFTER user_id');
CALL tp_add_index('posts', 'idx_posts_trip', 'KEY idx_posts_trip (trip_id)');
CALL tp_add_fk('posts', 'fk_posts_trip', 'CONSTRAINT fk_posts_trip FOREIGN KEY (trip_id) REFERENCES trips(id) ON DELETE SET NULL');

/* ----- Bản chụp lịch trình trong bài viết ----- */
CALL tp_add_column('posts', 'trip_snapshot', 'JSON NULL COMMENT ''Bản chụp lịch trình + chi phí lúc đăng / cập nhật'' AFTER trip_id');
CALL tp_add_column('posts', 'trip_snapshot_at', 'DATETIME NULL AFTER trip_snapshot');
CALL tp_add_column('posts', 'trip_snapshot_hash', 'CHAR(64) NULL COMMENT ''SHA-256 nội dung, để biết chuyến gốc đã đổi'' AFTER trip_snapshot_at');

CALL tp_add_column('trips', 'cloned_from_post_id', 'BIGINT NULL AFTER cloned_from_trip_id');
CALL tp_add_index('trips', 'idx_trips_cloned_from_post', 'KEY idx_trips_cloned_from_post (cloned_from_post_id)');
CALL tp_add_fk('trips', 'fk_trips_cloned_from_post', 'CONSTRAINT fk_trips_cloned_from_post FOREIGN KEY (cloned_from_post_id) REFERENCES posts(id) ON DELETE SET NULL');

/* ----- Nơi ở của chuyến đi ----- */
CREATE TABLE IF NOT EXISTS trip_stays (
    id              BIGINT        NOT NULL AUTO_INCREMENT,
    trip_id         BIGINT        NOT NULL,
    place_id        BIGINT        NULL,
    name            VARCHAR(255)  NOT NULL,
    address         VARCHAR(500)  NULL,
    latitude        DECIMAL(10,7) NULL,
    longitude       DECIMAL(10,7) NULL,
    check_in_date   DATE          NOT NULL,
    check_out_date  DATE          NOT NULL,
    note            TEXT          NULL,
    created_by      BIGINT        NULL,
    created_at      DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_trip_stays_trip (trip_id, check_in_date),
    CONSTRAINT fk_trip_stays_trip FOREIGN KEY (trip_id) REFERENCES trips (id) ON DELETE CASCADE,
    CONSTRAINT fk_trip_stays_place FOREIGN KEY (place_id) REFERENCES places (id) ON DELETE SET NULL,
    CONSTRAINT fk_trip_stays_creator FOREIGN KEY (created_by) REFERENCES users (id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

/* ----- Tuyển kiểm duyệt viên ----- */
CREATE TABLE IF NOT EXISTS moderator_recruitments (
    id BIGINT NOT NULL AUTO_INCREMENT,
    title VARCHAR(255) NOT NULL,
    summary VARCHAR(500) NULL COMMENT 'Mô tả ngắn, hiện trên banner / thông báo',
    content TEXT NOT NULL COMMENT 'Yêu cầu, quyền lợi, cách làm việc (văn bản thuần)',
    cover_image_url VARCHAR(500) NULL,
    slots INT NULL COMMENT 'Số lượng cần tuyển (NULL = không giới hạn)',
    deadline DATETIME NULL COMMENT 'Hạn nộp đơn (NULL = không có hạn)',
    status VARCHAR(20) NOT NULL DEFAULT 'DRAFT' COMMENT 'DRAFT, PUBLISHED, HIDDEN, CLOSED',
    is_featured BOOLEAN NOT NULL DEFAULT FALSE,
    featured_at DATETIME NULL COMMENT 'Lúc bật ưu tiên (banner lấy bài mới nhất)',
    created_by BIGINT NULL,
    published_at DATETIME NULL COMMENT 'Lần đăng đầu tiên (đã gửi thông báo)',
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_mod_recruit_status (status, is_featured, featured_at),
    KEY idx_mod_recruit_published (status, published_at),
    CONSTRAINT fk_mod_recruit_creator FOREIGN KEY (created_by) REFERENCES users(id) ON DELETE SET NULL,
    CONSTRAINT chk_mod_recruit_status CHECK (status IN ('DRAFT', 'PUBLISHED', 'HIDDEN', 'CLOSED')),
    CONSTRAINT chk_mod_recruit_slots CHECK (slots IS NULL OR slots > 0)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS moderator_applications (
    id BIGINT NOT NULL AUTO_INCREMENT,
    recruitment_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    motivation TEXT NOT NULL COMMENT 'Vì sao muốn làm kiểm duyệt viên',
    experience TEXT NULL COMMENT 'Kinh nghiệm kiểm duyệt / quản lý cộng đồng',
    weekly_hours INT NULL COMMENT 'Số giờ có thể dành mỗi tuần',
    contact_phone VARCHAR(20) NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING, APPROVED, REJECTED, WITHDRAWN',
    admin_note TEXT NULL,
    reviewed_by BIGINT NULL,
    reviewed_at DATETIME NULL,
    submitted_at DATETIME NOT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uq_mod_app_user (recruitment_id, user_id),
    KEY idx_mod_app_status (recruitment_id, status, submitted_at),
    KEY idx_mod_app_pending (status),
    KEY idx_mod_app_user (user_id),
    CONSTRAINT fk_mod_app_recruit FOREIGN KEY (recruitment_id) REFERENCES moderator_recruitments(id) ON DELETE CASCADE,
    CONSTRAINT fk_mod_app_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    CONSTRAINT fk_mod_app_reviewer FOREIGN KEY (reviewed_by) REFERENCES users(id) ON DELETE SET NULL,
    CONSTRAINT chk_mod_app_status CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'WITHDRAWN')),
    CONSTRAINT chk_mod_app_hours CHECK (weekly_hours IS NULL OR weekly_hours BETWEEN 1 AND 168)
) ENGINE=InnoDB;
