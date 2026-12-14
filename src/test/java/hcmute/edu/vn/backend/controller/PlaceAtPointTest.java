package hcmute.edu.vn.backend.controller;

import hcmute.edu.vn.backend.dto.PlaceAtPointResult;
import hcmute.edu.vn.backend.entity.Place;
import hcmute.edu.vn.backend.repository.PlaceRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Bấm vào icon trên nền bản đồ -> tìm Place trong DB quanh chỗ bấm. */
class PlaceAtPointTest {

    private static final double LAT = 11.9350;
    private static final double LNG = 108.4324;
    /** ~1 m theo vĩ độ. */
    private static final double M = 1 / 111_320.0;

    private static Place place(long id, String name, String type, double metersNorth) {
        Place place = new Place();
        place.setId(id);
        place.setProvider("OVERTURE");
        place.setName(name);
        place.setPlaceType(type);
        place.setDestination("Đà Lạt");
        place.setLatitude(BigDecimal.valueOf(LAT + metersNorth * M));
        place.setLongitude(BigDecimal.valueOf(LNG));
        return place;
    }

    private static List<PlaceAtPointResult> call(List<Place> inBox, double radius, int limit) {
        PlaceRepository repository = mock(PlaceRepository.class);
        when(repository.findPublicPlacesInBox(anyDouble(), anyDouble(), anyDouble(), anyDouble(), anyInt())).thenReturn(inBox);
        return new PlaceSearchController(repository).placesAt(LAT, LNG, radius, limit).getBody();
    }

    @Test
    @DisplayName("TC-PLACE-001: Tìm địa điểm tại điểm chạm bản đồ: trong bán kính, gần nhất trước")
    void returnsPlacesInsideRadiusNearestFirst() {
        List<PlaceAtPointResult> results = call(List.of(
                place(1, "Quán xa", "RESTAURANT", 35),
                place(2, "BBQ Mọ Tề", "RESTAURANT", 6),
                place(3, "Ngoài bán kính", "CAFE", 70)), 40, 4);

        assertEquals(List.of(2L, 1L), results.stream().map(PlaceAtPointResult::id).toList());
        assertEquals(6, results.get(0).distanceMeters());
        assertEquals("Đà Lạt", results.get(0).destination());
    }

    @Test
    @DisplayName("TC-PLACE-002: Gộp địa điểm trùng từ nhiều nguồn, giữ bản gần nhất")
    void mergesDuplicatesFromDifferentSourcesKeepingTheNearest() {
        List<PlaceAtPointResult> results = call(List.of(
                place(1, "Colline Dalat", "ACCOMMODATION", 20),
                place(2, "Hôtel Colline Dalat", "ACCOMMODATION", 4)), 40, 4);

        assertEquals(1, results.size());
        assertEquals(2L, results.get(0).id());
    }

    @Test
    @DisplayName("TC-PLACE-003 (biên): Giới hạn số kết quả và kẹp bán kính tìm kiếm")
    void limitsAndClampsTheRadius() {
        // Bán kính 5000 m bị chặn còn 150 m: điểm 200 m không được trả
        List<PlaceAtPointResult> far = call(List.of(place(1, "Rất xa", "CAFE", 200)), 5000, 4);
        assertTrue(far.isEmpty());

        List<PlaceAtPointResult> limited = call(List.of(
                place(1, "A", "CAFE", 1), place(2, "B", "RESTAURANT", 2), place(3, "C", "ATTRACTION", 3)), 40, 2);
        assertEquals(2, limited.size());
    }

    @Test
    @DisplayName("TC-PLACE-004: Tọa độ không hợp lệ → rỗng, không truy vấn DB")
    void invalidCoordinatesReturnNothingWithoutQuerying() {
        PlaceRepository repository = mock(PlaceRepository.class);
        assertTrue(new PlaceSearchController(repository).placesAt(200, LNG, 40, 4).getBody().isEmpty());
        verifyNoInteractions(repository);
    }
}
