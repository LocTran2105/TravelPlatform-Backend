package hcmute.edu.vn.backend.dto;

import java.math.BigDecimal;

/** Địa điểm bản đồ (OSM hoặc Overture) đề xuất cho Admin xác nhận khi duyệt Business. */
public record AdminOsmPlaceCandidateResponse(
        Long id,
        String provider,
        String providerPlaceId,
        String name,
        String address,
        String placeType,
        BigDecimal latitude,
        BigDecimal longitude,
        Double distanceMeters
) { }
