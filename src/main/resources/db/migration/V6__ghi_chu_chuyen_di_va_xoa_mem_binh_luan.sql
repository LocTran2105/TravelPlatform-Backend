/* ============================================================================
   V6 - Hoàn thiện nghiệp vụ trước khi deploy
   - trips.notes / trips.note_sections: ghi chú chung + các mục tùy chỉnh của chuyến đi
     (note_sections là JSON [{title, content}]), trước đây chỉ nằm trên trình duyệt nên mất khi tải lại.
   - post_comments.status nhận thêm 'DELETED': xóa bình luận là xóa mềm, kiểm duyệt viên vẫn xem được
     bình luận đã bị báo cáo dù tác giả đã xóa.
   ============================================================================ */
CALL tp_add_column('trips', 'notes', 'TEXT NULL COMMENT ''Ghi chú chung của chuyến đi''');
CALL tp_add_column('trips', 'note_sections', 'TEXT NULL COMMENT ''Các mục tùy chỉnh dạng JSON''');

SET @tp_has_comment_chk = (SELECT COUNT(*) FROM information_schema.TABLE_CONSTRAINTS
                           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'post_comments'
                             AND CONSTRAINT_NAME = 'chk_post_comments_status');
SET @tp_sql = IF(@tp_has_comment_chk > 0,
                 'ALTER TABLE post_comments DROP CHECK chk_post_comments_status',
                 'SELECT 1');
PREPARE tp_stmt FROM @tp_sql;
EXECUTE tp_stmt;
DEALLOCATE PREPARE tp_stmt;
ALTER TABLE post_comments
    ADD CONSTRAINT chk_post_comments_status CHECK (status IN ('PUBLISHED', 'HIDDEN', 'DELETED'));
