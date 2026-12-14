package hcmute.edu.vn.backend.dto;

import java.math.BigDecimal;

/**
 * Địa điểm đề xuất cho Admin xác nhận khi duyệt Business: dữ liệu bản đồ (OSM, Overture) quanh vị trí,
 * cộng địa điểm Business đang liên kết từ lần duyệt trước (currentLink = true, có thể là Place PARTNER).
 */
public record AdminOsmPlaceCandidateResponse(
        Long id,
        String provider,
        String providerPlaceId,
        String name,
        String address,
        String placeType,
        BigDecimal latitude,
        BigDecimal longitude,
        Double distanceMeters,
        boolean currentLink
) { }
