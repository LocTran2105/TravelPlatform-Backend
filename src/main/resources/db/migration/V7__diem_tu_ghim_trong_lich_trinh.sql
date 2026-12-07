/* ============================================================================
   V7 - Điểm tự ghim trong lịch trình
   - trip_destinations.custom_pin: người dùng tự ghim vị trí trên bản đồ cho địa điểm chưa có trong hệ thống
     (quán vừa mở...). Chỉ dùng để tính đường đi; không tạo dòng trong places nên không có gợi ý,
     bài viết hay thông báo. Giao diện hiển thị thẻ khác màu.
   ============================================================================ */
CALL tp_add_column('trip_destinations', 'custom_pin', 'BOOLEAN NOT NULL DEFAULT FALSE COMMENT ''Điểm người dùng tự ghim, không thuộc places'' AFTER place_id');
