package hcmute.edu.vn.backend.service;

import hcmute.edu.vn.backend.entity.Place;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Dữ liệu bản đồ nạp sẵn (Overture) được đối xử như OSM; bản trùng giữa các nguồn bị gộp. */
class MapDataPlaceTest {

    private static Place place(String provider, String name, double lat, double lon, List<String> categories) {
        Place place = new Place();
        place.setProvider(provider);
        place.setName(name);
        place.setLatitude(BigDecimal.valueOf(lat));
        place.setLongitude(BigDecimal.valueOf(lon));
        place.setCategories(categories);
        return place;
    }

    @Test
    @DisplayName("TC-PLACE-005: Nhãn tin cậy: Overture/OSM là dữ liệu bản đồ, đối tác là đã xác minh")
    void overtureAndOsmAreMapDataButPartnerIsNot() {
        assertTrue(OsmPlaceDiscoveryService.isMapDataProvider("OSM"));
        assertTrue(OsmPlaceDiscoveryService.isMapDataProvider(" overture "));
        assertFalse(OsmPlaceDiscoveryService.isMapDataProvider("PARTNER"));
        assertFalse(OsmPlaceDiscoveryService.isMapDataProvider(null));
    }

    @Test
    @DisplayName("TC-PLACE-006: Cùng tên, ở gần → coi là một địa điểm giữa các nguồn")
    void sameNameNearbyIsOnePlaceAcrossSources() {
        Place partner = place("PARTNER", "Hôtel Colline Dalat", 11.9423, 108.4372, null);
        Place overture = place("OVERTURE", "Colline Dalat", 11.94235, 108.43725, null);
        assertTrue(OsmPlaceDiscoveryService.samePlace(partner, overture));
    }

    @Test
    @DisplayName("TC-PLACE-007: Cùng tên nhưng xa, hoặc khác tên → không gộp")
    void sameNameFarAwayOrDifferentNameIsNotTheSamePlace() {
        Place a = place("OVERTURE", "Phở Thìn", 21.0170, 105.8550, null);
        Place branch = place("OVERTURE", "Phở Thìn", 21.0400, 105.8300, null); // chi nhánh khác, cách ~3 km
        Place neighbour = place("OVERTURE", "Bún Chả Hương Liên", 21.0171, 105.8551, null);
        assertFalse(OsmPlaceDiscoveryService.samePlace(a, branch));
        assertFalse(OsmPlaceDiscoveryService.samePlace(a, neighbour));
    }

    @Test
    @DisplayName("TC-PLACE-008: Quán cà phê mang tên địa danh không bị nhận nhầm là địa danh")
    void cafeNamedAfterLandmarkIsNotTheLandmark() {
        Place bridge = place("OSM", "Chùa Cầu Hội An", 15.8771, 108.3260, null);
        bridge.setPlaceType("ATTRACTION");
        Place cafe = place("OVERTURE", "Cà phê Chùa Cầu", 15.8772, 108.3261, null);
        cafe.setPlaceType("CAFE");
        assertFalse(OsmPlaceDiscoveryService.samePlace(bridge, cafe));
    }

    @Test
    @DisplayName("TC-PLACE-009: Độ tin cậy nguồn đọc từ danh mục")
    void sourceConfidenceIsReadFromCategories() {
        assertEquals(0.93, OsmPlaceDiscoveryService.sourceConfidence(
                place("OVERTURE", "A", 0, 0, List.of("source=overture", "confidence=0.93"))), 1e-9);
        assertEquals(0.75, OsmPlaceDiscoveryService.sourceConfidence(place("OSM", "B", 0, 0, null)), 1e-9);
    }

    @Test
    @DisplayName("TC-PLACE-010: Điểm tham quan được tuyển chọn nhận diện từ danh mục")
    void curatedAttractionIsRecognisedFromCategories() {
        assertTrue(OsmPlaceDiscoveryService.isCurated(
                place("OSM", "Chùa Cầu", 15.8771, 108.3260, List.of("source=osm", "curated=true"))));
        assertFalse(OsmPlaceDiscoveryService.isCurated(
                place("OVERTURE", "An Bang Beach", 15.913, 108.341, List.of("source=overture"))));
        assertFalse(OsmPlaceDiscoveryService.isCurated(place("OSM", "X", 0, 0, null)));
    }
}
