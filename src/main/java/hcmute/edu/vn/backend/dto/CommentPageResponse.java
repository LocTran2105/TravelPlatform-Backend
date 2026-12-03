package hcmute.edu.vn.backend.dto;

import java.util.List;

/**
 * Một trang bình luận: các bình luận gốc (kèm trả lời), cũ trước mới sau.
 *  - hasMore    : còn bình luận cũ hơn
 *  - nextBefore : gửi lại làm tham số "before" để lấy phần cũ hơn (null nếu hết)
 *  - total      : tổng số bình luận đang hiển thị của bài (gồm cả trả lời)
 */
public record CommentPageResponse(List<CommentResponse> items, boolean hasMore, Long nextBefore, long total) {}
