package hcmute.edu.vn.backend.dto;

import java.math.BigDecimal;

/**
 * Địa điểm trong DB nằm sát chỗ người dùng bấm trên bản đồ (bấm vào icon có sẵn trên nền Google/OSM).
 * distanceMeters: khoảng cách tới chỗ bấm, kết quả đã xếp gần trước.
 * verified = true khi Place thuộc một Business đã được Admin duyệt và đang công khai.
 */
public record PlaceAtPointResult(
        Long id,
        String name,
        String address,
        String destination,
        String placeType,
        String provider,
        BigDecimal latitude,
        BigDecimal longitude,
        BigDecimal rating,
        Integer ratingCount,
        boolean verified,
        int distanceMeters
) {
}
