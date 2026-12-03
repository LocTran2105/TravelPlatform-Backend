package hcmute.edu.vn.backend.dto;

import java.util.List;
import java.util.Map;

/**
 * Một trang đánh giá của địa điểm. average / total / distribution tính trên TẤT CẢ đánh giá đang hiển thị,
 * không chỉ trang này.
 */
public record PlaceReviewPageResponse(
        List<PlaceReviewResponse> items,
        boolean hasMore,
        long total,
        double average,
        Map<Integer, Long> distribution) {}
