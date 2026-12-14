package hcmute.edu.vn.backend.service;

import hcmute.edu.vn.backend.entity.Trip;
import hcmute.edu.vn.backend.entity.User;
import hcmute.edu.vn.backend.repository.TripPreferenceRepository;
import hcmute.edu.vn.backend.repository.TripRepository;
import hcmute.edu.vn.backend.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.http.HttpStatus;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Mô-đun PLACE – gợi ý/tìm địa điểm theo chuyến đi chỉ dành cho người xem được chuyến đi (AC-PLACE-02, BUG-15).
 * Chuyến không xem được trả 404 và KHÔNG dùng điểm đến của chuyến để tìm địa điểm.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class RecommendationAccessTest {

    private static final String OWNER = "owner@test.com";
    private static final String STRANGER = "stranger@test.com";

    @Mock TripRepository tripRepository;
    @Mock TripPreferenceRepository tripPreferenceRepository;
    @Mock OsmPlaceDiscoveryService osmPlaceDiscoveryService;
    @Mock TripService tripService;
    @Mock UserRepository userRepository;

    @InjectMocks RecommendationService service;

    private Trip trip;
    private User owner, stranger;

    @BeforeEach
    void setUp() {
        owner = new User();
        owner.setId(2L);
        owner.setEmail(OWNER);
        stranger = new User();
        stranger.setId(9L);
        stranger.setEmail(STRANGER);
        trip = new Trip();
        trip.setId(10L);
        trip.setUser(owner);
        trip.setVisibility("PRIVATE");
        trip.setDestination("Sa Pa");
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        when(tripRepository.findById(404L)).thenReturn(Optional.empty());
        when(userRepository.findByEmail(OWNER)).thenReturn(Optional.of(owner));
        when(userRepository.findByEmail(STRANGER)).thenReturn(Optional.of(stranger));
        when(tripService.canView(trip, owner)).thenReturn(true);
        when(tripService.canView(trip, stranger)).thenReturn(false);
        when(osmPlaceDiscoveryService.normalizeCategory(anyString())).thenReturn("TOURIST_ATTRACTION");
        when(osmPlaceDiscoveryService.discoverAndPersistPlaces(anyString(), anyString(), anyInt(), anyInt())).thenReturn(List.of());
    }

    @Test
    @DisplayName("TC-PLACE-017: Người ngoài gọi gợi ý địa điểm cho chuyến đi RIÊNG TƯ, hoặc chuyến không tồn tại → 404, không dùng điểm đến của chuyến")
    void privateTrip_isRejected() {
        assertThatThrownBy(() -> service.getRecommendationsForTrip(10L, STRANGER))
                .isInstanceOf(TripAccessException.class).extracting("status").isEqualTo(HttpStatus.NOT_FOUND);
        assertThatThrownBy(() -> service.getRecommendationsForTrip(404L, OWNER))
                .isInstanceOf(TripAccessException.class).extracting("status").isEqualTo(HttpStatus.NOT_FOUND);
        assertThatThrownBy(() -> service.discoverForViewer(10L, "Đà Lạt", "CAFE", 8, STRANGER))
                .isInstanceOf(TripAccessException.class);
        verify(osmPlaceDiscoveryService, never()).discoverAndPersistPlaces(anyString(), anyString(), anyInt(), anyInt());
    }

    @Test
    @DisplayName("TC-PLACE-018 (đơn vị): Người xem được chuyến đi nhận gợi ý theo điểm đến của chuyến; tìm theo điểm đến không kèm chuyến đi không cần kiểm tra quyền")
    void viewer_getsRecommendations() {
        assertThat(service.getRecommendationsForTrip(10L, OWNER)).isEmpty();
        verify(osmPlaceDiscoveryService).discoverAndPersistPlaces(eq("Sa Pa"), anyString(), anyInt(), anyInt());

        service.discoverForViewer(null, "Đà Lạt", "CAFE", 8, STRANGER);
        verify(osmPlaceDiscoveryService).discoverAndPersistPlaces(eq("Đà Lạt"), anyString(), anyInt(), anyInt());
    }
}
