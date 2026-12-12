package hcmute.edu.vn.backend.service;

import hcmute.edu.vn.backend.entity.Trip;
import hcmute.edu.vn.backend.entity.TripDay;
import hcmute.edu.vn.backend.entity.User;
import hcmute.edu.vn.backend.repository.TripDayRepository;
import hcmute.edu.vn.backend.repository.TripRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.http.HttpStatus;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Mô-đun ITIN – kiểm thử đơn vị TripDayService (API thêm ngày, AC-ITIN-02).
 * TC-ITIN-011 (trùng số ngày), TC-ITIN-012 (ngày thứ 61), TC-ITIN-013 (tự lấy ngày kế tiếp).
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class TripDayServiceTest {

    private static final String OWNER = "owner@test.com";

    @Mock TripDayRepository tripDayRepository;
    @Mock TripRepository tripRepository;
    @Mock TripAccessService accessService;
    @Mock TripActivityService activityService;

    @InjectMocks TripDayService tripDayService;

    @BeforeEach
    void setUp() {
        when(tripDayRepository.save(any(TripDay.class))).thenAnswer(inv -> inv.getArgument(0));
        when(tripRepository.save(any(Trip.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    /** Chuyến đi có {@code days} ngày liên tiếp bắt đầu từ {@code start}. */
    private Trip tripWithDays(int days, LocalDate start) {
        User owner = new User();
        owner.setId(1L);
        owner.setEmail(OWNER);
        Trip trip = new Trip();
        trip.setId(7L);
        trip.setUser(owner);
        trip.setStartDate(start);
        trip.setEndDate(start.plusDays(days - 1L));
        trip.setTripDays(new ArrayList<>());
        for (int i = 0; i < days; i++) {
            TripDay d = new TripDay();
            d.setId(100L + i);
            d.setTrip(trip);
            d.setDayNumber(i + 1);
            d.setDayDate(start.plusDays(i));
            trip.getTripDays().add(d);
        }
        when(tripRepository.findById(7L)).thenReturn(Optional.of(trip));
        return trip;
    }

    @Test
    @DisplayName("TC-ITIN-007 (đơn vị): OWNER thêm ngày kế tiếp 4 vào chuyến 3 ngày")
    void addNextDay_isSaved() throws Exception {
        tripWithDays(3, LocalDate.of(2027, 1, 10));

        TripDay saved = tripDayService.addDayToTrip(7L, 4, LocalDate.of(2027, 1, 13), OWNER);

        assertThat(saved.getDayNumber()).isEqualTo(4);
        assertThat(saved.getDayDate()).isEqualTo(LocalDate.of(2027, 1, 13));
    }

    @Test
    @DisplayName("TC-ITIN-011: Thêm ngày trùng số ngày đã có bị từ chối, không lưu")
    void duplicateDayNumber_isRejected() {
        tripWithDays(3, LocalDate.of(2027, 1, 10));

        assertThatThrownBy(() -> tripDayService.addDayToTrip(7L, 2, null, OWNER))
                .isInstanceOf(Exception.class);
        verify(tripDayRepository, never()).save(any());
    }

    @Test
    @DisplayName("TC-ITIN-012: Thêm ngày thứ 61 bị từ chối (tối đa 60 ngày)")
    void day61_isRejected() {
        tripWithDays(60, LocalDate.of(2027, 1, 1));

        assertThatThrownBy(() -> tripDayService.addDayToTrip(7L, 61, null, OWNER))
                .hasMessageContaining("tối đa 60 ngày");
        verify(tripDayRepository, never()).save(any());
    }

    @Test
    @DisplayName("TC-ITIN-013: Không gửi dayDate thì ngày mới là ngày cuối + 1 và ngày kết thúc chuyến đi được cập nhật")
    void missingDate_usesNextDate_andExtendsTrip() throws Exception {
        Trip trip = tripWithDays(3, LocalDate.of(2027, 1, 10));

        TripDay saved = tripDayService.addDayToTrip(7L, 4, null, OWNER);

        assertThat(saved.getDayDate()).isEqualTo(LocalDate.of(2027, 1, 13));
        assertThat(trip.getEndDate()).isEqualTo(LocalDate.of(2027, 1, 13));
        ArgumentCaptor<Trip> captor = ArgumentCaptor.forClass(Trip.class);
        verify(tripRepository).save(captor.capture());
        assertThat(captor.getValue().getEndDate()).isEqualTo(LocalDate.of(2027, 1, 13));
    }

    @Test
    @DisplayName("TC-ITIN-008 (đơn vị): VIEWER thêm ngày bị từ chối 403, không lưu")
    void viewer_isRejected() {
        Trip trip = tripWithDays(3, LocalDate.of(2027, 1, 10));
        doThrow(new TripAccessException(HttpStatus.FORBIDDEN, "Bạn chỉ có quyền xem chuyến đi này, không thể chỉnh sửa."))
                .when(accessService).requireEdit(trip, "viewer@test.com");

        assertThatThrownBy(() -> tripDayService.addDayToTrip(7L, 4, null, "viewer@test.com"))
                .isInstanceOf(TripAccessException.class);
        verify(tripDayRepository, never()).save(any());
    }

    @Test
    @DisplayName("TC-ITIN-010 (đơn vị): Chuyến đi không tồn tại")
    void unknownTrip_isRejected() {
        when(tripRepository.findById(404L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> tripDayService.addDayToTrip(404L, 1, null, OWNER))
                .hasMessageContaining("Không tìm thấy chuyến đi");
    }
}
