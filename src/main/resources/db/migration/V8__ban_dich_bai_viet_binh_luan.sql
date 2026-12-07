/* ============================================================================
   V8 - Bản dịch bài viết / bình luận ("Xem bản dịch" kiểu Facebook)
   - content_translations: bản dịch do AI tạo cho caption bài viết (POST) và bình luận (COMMENT),
     mỗi nội dung một dòng cho mỗi ngôn ngữ đích. Lưu lại để người xem sau không phải gọi AI lần nữa.
   - source_hash: SHA-256 nội dung gốc lúc dịch; tác giả sửa bài/bình luận thì hash khác -> dịch lại.
   - Không có khóa ngoại vì content_id trỏ tới hai bảng khác nhau tùy content_type.
   ============================================================================ */
CREATE TABLE IF NOT EXISTS content_translations (
    id              BIGINT       NOT NULL AUTO_INCREMENT,
    content_type    VARCHAR(20)  NOT NULL COMMENT 'POST (caption bài viết) hoặc COMMENT (bình luận)',
    content_id      BIGINT       NOT NULL COMMENT 'posts.id hoặc post_comments.id',
    target_lang     VARCHAR(5)   NOT NULL COMMENT 'Ngôn ngữ đích: vi, en',
    source_hash     VARCHAR(64)  NOT NULL COMMENT 'SHA-256 nội dung gốc lúc dịch',
    source_lang     VARCHAR(10)  NULL     COMMENT 'Ngôn ngữ gốc do AI nhận ra (vi, en, ...)',
    translated_text TEXT         NOT NULL,
    created_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uq_content_translation (content_type, content_id, target_lang)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
