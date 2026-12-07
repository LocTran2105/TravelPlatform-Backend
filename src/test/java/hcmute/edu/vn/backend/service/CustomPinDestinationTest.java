package hcmute.edu.vn.backend.service;

import hcmute.edu.vn.backend.dto.DestinationRequest;
import hcmute.edu.vn.backend.entity.Trip;
import hcmute.edu.vn.backend.entity.TripDay;
import hcmute.edu.vn.backend.entity.TripDestination;
import hcmute.edu.vn.backend.repository.PlaceRepository;
import hcmute.edu.vn.backend.repository.TripDayRepository;
import hcmute.edu.vn.backend.repository.TripDestinationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;

/** Điểm tự ghim: phải có tọa độ, không gắn Place; chỉ điểm tự ghim mới được sửa tên/vị trí. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class CustomPinDestinationTest {

    @Mock private TripDestinationRepository tripDestinationRepository;
    @Mock private TripDayRepository tripDayRepository;
    @Mock private TripAccessService accessService;
    @Mock private TripActivityService activityService;
    @Mock private PlaceRepository placeRepository;
    @InjectMocks private TripDestinationService service;

    private TripDay day;

    @BeforeEach
    void setUp() {
        day = new TripDay();
        day.setId(5L);
        day.setDayNumber(1);
        day.setTrip(new Trip());
        when(tripDayRepository.findById(5L)).thenReturn(Optional.of(day));
        when(tripDestinationRepository.findByTripDay_IdOrderByOrderIndexAsc(anyLong())).thenReturn(List.of());
        when(tripDestinationRepository.save(any(TripDestination.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private static DestinationRequest pin(String name, Double lat, Double lng) {
        DestinationRequest request = new DestinationRequest();
        request.setPlaceName(name);
        request.setLatitude(lat);
        request.setLongitude(lng);
        request.setCustomPin(true);
        return request;
    }

    @Test
    void pinIsSavedWithCoordinatesAndNoPlace() throws Exception {
        TripDestination saved = service.addDestinationToDay(5L, pin("  Quán mới mở  ", 11.9404, 108.4583), "a@b.vn");
        assertTrue(saved.getCustomPin());
        assertNull(saved.getPlace());
        assertEquals("Quán mới mở", saved.getPlaceName());
        assertEquals(0, saved.getLatitude().compareTo(BigDecimal.valueOf(11.9404)));
    }

    @Test
    void pinWithoutCoordinatesOrWithPlaceIdIsRejected() {
        Exception noCoords = assertThrows(Exception.class,
                () -> service.addDestinationToDay(5L, pin("Quán mới", null, null), "a@b.vn"));
        assertTrue(noCoords.getMessage().contains("vị trí"));

        DestinationRequest withPlace = pin("Quán mới", 11.94, 108.45);
        withPlace.setPlaceId(9L);
        when(placeRepository.findById(9L)).thenReturn(Optional.empty());
        assertThrows(Exception.class, () -> service.addDestinationToDay(5L, withPlace, "a@b.vn"));
        verify(tripDestinationRepository, never()).save(any());
    }

    @Test
    void tooLongPinNameIsRejected() {
        assertThrows(Exception.class,
                () -> service.addDestinationToDay(5L, pin("x".repeat(121), 11.94, 108.45), "a@b.vn"));
    }

    @Test
    void onlyPinsCanBeMovedOrRenamed() throws Exception {
        TripDestination pinned = new TripDestination();
        pinned.setId(1L);
        pinned.setTripDay(day);
        pinned.setCustomPin(true);
        pinned.setPlaceName("Cũ");
        when(tripDestinationRepository.findById(1L)).thenReturn(Optional.of(pinned));

        service.updateDestinationProperty(1L, "location", Map.of("latitude", 22.335, "longitude", "103.84"), "a@b.vn");
        service.updateDestinationProperty(1L, "placeName", "Homestay Mây", "a@b.vn");
        assertEquals(0, pinned.getLatitude().compareTo(new BigDecimal("22.335")));
        assertEquals(0, pinned.getLongitude().compareTo(new BigDecimal("103.84")));
        assertEquals("Homestay Mây", pinned.getPlaceName());

        Exception badCoord = assertThrows(Exception.class, () -> service.updateDestinationProperty(
                1L, "location", Map.of("latitude", 95, "longitude", 103.8), "a@b.vn"));
        assertTrue(badCoord.getMessage().contains("Tọa độ"));

        TripDestination normal = new TripDestination();
        normal.setId(2L);
        normal.setTripDay(day);
        normal.setCustomPin(false);
        when(tripDestinationRepository.findById(2L)).thenReturn(Optional.of(normal));
        assertThrows(Exception.class, () -> service.updateDestinationProperty(
                2L, "location", Map.of("latitude", 22.3, "longitude", 103.8), "a@b.vn"));
        assertThrows(Exception.class, () -> service.updateDestinationProperty(2L, "placeName", "Đổi tên", "a@b.vn"));
    }
}
