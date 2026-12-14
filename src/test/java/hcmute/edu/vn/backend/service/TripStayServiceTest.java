package hcmute.edu.vn.backend.service;

import hcmute.edu.vn.backend.dto.TripStayDtos.StayRequest;
import hcmute.edu.vn.backend.dto.TripStayDtos.StayResponse;
import hcmute.edu.vn.backend.entity.Place;
import hcmute.edu.vn.backend.entity.Trip;
import hcmute.edu.vn.backend.entity.TripStay;
import hcmute.edu.vn.backend.repository.PlaceRepository;
import hcmute.edu.vn.backend.repository.TripStayRepository;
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

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Mô-đun ITIN – kiểm thử đơn vị TripStayService (quản lý nơi lưu trú, AC-ITIN-07, UC_22).
 * Chuyến đi mẫu: 10/01/2027 – 12/01/2027.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class TripStayServiceTest {

    private static final String EDITOR = "editor@test.com";
    private static final Long TRIP_ID = 7L;
    private static final LocalDate START = LocalDate.of(2027, 1, 10);
    private static final LocalDate END = LocalDate.of(2027, 1, 12);

    @Mock TripStayRepository stayRepository;
    @Mock PlaceRepository placeRepository;
    @Mock UserRepository userRepository;
    @Mock TripAccessService accessService;
    @Mock TripActivityService activityService;

    @InjectMocks TripStayService service;

    private Trip trip;
    private final List<TripStay> existing = new ArrayList<>();

    @BeforeEach
    void setUp() {
        trip = new Trip();
        trip.setId(TRIP_ID);
        trip.setStartDate(START);
        trip.setEndDate(END);
        when(accessService.requireEdit(TRIP_ID, EDITOR)).thenReturn(trip);
        when(stayRepository.findByTripIdOrderByCheckInDateAscIdAsc(TRIP_ID)).thenReturn(existing);
        when(stayRepository.save(any(TripStay.class))).thenAnswer(inv -> {
            TripStay s = inv.getArgument(0);
            if (s.getId() == null) s.setId(55L);
            return s;
        });
        when(userRepository.findByEmail(EDITOR)).thenReturn(Optional.empty());
    }

    private static StayRequest stay(String name, LocalDate in, LocalDate out) {
        return new StayRequest(null, name, null, null, null, in, out, null);
    }

    private TripStay saved(Long id, Long tripId) {
        TripStay s = new TripStay();
        s.setId(id);
        s.setTripId(tripId);
        s.setName("Khách sạn cũ");
        s.setCheckInDate(START);
        s.setCheckOutDate(END);
        when(stayRepository.findById(id)).thenReturn(Optional.of(s));
        return s;
    }

    @Test
    @DisplayName("TC-ITIN-052 (đơn vị): Thêm nơi ở hợp lệ 2 đêm → lưu, nights = 2, ghi lịch sử STAY_ADDED")
    void validStay_isSaved() {
        StayResponse res = service.create(TRIP_ID, stay("  Khách sạn Hoa Hồng  ", START, END), EDITOR);

        assertThat(res.name()).isEqualTo("Khách sạn Hoa Hồng");
        assertThat(res.nights()).isEqualTo(2);
        verify(activityService).log(eq(trip), eq(EDITOR), eq(TripActivityService.STAY_ADDED), eq("STAY"),
                eq(55L), eq("Khách sạn Hoa Hồng"), any());
    }

    @Test
    @DisplayName("TC-ITIN-053: Chọn địa điểm có sẵn (placeId) không nhập tên → lấy tên, địa chỉ, tọa độ từ địa điểm")
    void placeId_fillsNameAddressAndCoordinates() {
        Place place = new Place();
        place.setId(9L);
        place.setName("Ana Mandara Villas");
        place.setAddress("Lê Lai, Đà Lạt");
        place.setLatitude(new BigDecimal("11.9416"));
        place.setLongitude(new BigDecimal("108.4383"));
        when(placeRepository.findById(9L)).thenReturn(Optional.of(place));

        StayResponse res = service.create(TRIP_ID, new StayRequest(9L, null, null, null, null, START, END, null), EDITOR);

        assertThat(res.placeId()).isEqualTo(9L);
        assertThat(res.name()).isEqualTo("Ana Mandara Villas");
        assertThat(res.address()).isEqualTo("Lê Lai, Đà Lạt");
        assertThat(res.latitude()).isEqualByComparingTo("11.9416");
        assertThat(res.longitude()).isEqualByComparingTo("108.4383");
    }

    @Test
    @DisplayName("TC-ITIN-054 (đơn vị): Không có tên và không chọn địa điểm → 400, không lưu")
    void missingName_isRejected() {
        assertThatThrownBy(() -> service.create(TRIP_ID, stay("   ", START, END), EDITOR))
                .isInstanceOf(TripAccessException.class)
                .hasMessage("Vui lòng nhập tên nơi ở.")
                .extracting("status").isEqualTo(HttpStatus.BAD_REQUEST);
        verify(stayRepository, never()).save(any());
    }

    @Test
    @DisplayName("TC-ITIN-055 (đơn vị): Thiếu ngày; ngày trả phòng bằng ngày nhận phòng → 400")
    void invalidDates_areRejected() {
        assertThatThrownBy(() -> service.create(TRIP_ID, stay("KS", null, END), EDITOR))
                .hasMessage("Vui lòng chọn ngày nhận phòng và trả phòng.");
        assertThatThrownBy(() -> service.create(TRIP_ID, stay("KS", START, START), EDITOR))
                .hasMessage("Ngày trả phòng phải sau ngày nhận phòng.");
        verify(stayRepository, never()).save(any());
    }

    @Test
    @DisplayName("TC-ITIN-056: Biên thời gian chuyến đi: nhận phòng trước 1 ngày, trả phòng sau 1 ngày được; lệch 2 ngày bị từ chối")
    void stayWindow_allowsOneDayEitherSide() {
        assertThat(service.create(TRIP_ID, stay("KS", START.minusDays(1), END.plusDays(1)), EDITOR).nights()).isEqualTo(4);

        assertThatThrownBy(() -> service.create(TRIP_ID, stay("KS", START.minusDays(2), END), EDITOR))
                .hasMessage("Ngày nhận phòng phải nằm trong thời gian chuyến đi.");
        assertThatThrownBy(() -> service.create(TRIP_ID, stay("KS", START, END.plusDays(2)), EDITOR))
                .hasMessage("Ngày trả phòng phải nằm trong thời gian chuyến đi.");
    }

    @Test
    @DisplayName("TC-ITIN-057: Một nơi ở đúng 60 đêm được chấp nhận; 61 đêm bị từ chối")
    void sixtyNights_isTheLimit() {
        trip.setEndDate(START.plusDays(70));
        assertThat(service.create(TRIP_ID, stay("KS", START, START.plusDays(60)), EDITOR).nights()).isEqualTo(60);
        assertThatThrownBy(() -> service.create(TRIP_ID, stay("KS", START, START.plusDays(61)), EDITOR))
                .hasMessage("Một nơi ở tối đa 60 đêm.");
    }

    @Test
    @DisplayName("TC-ITIN-058: Chỉ nhập vĩ độ, hoặc vĩ độ 91 → 400 “Tọa độ nơi ở không hợp lệ.”")
    void invalidCoordinates_areRejected() {
        StayRequest onlyLat = new StayRequest(null, "KS", null, new BigDecimal("11.9"), null, START, END, null);
        StayRequest lat91 = new StayRequest(null, "KS", null, new BigDecimal("91"), new BigDecimal("108"), START, END, null);
        assertThatThrownBy(() -> service.create(TRIP_ID, onlyLat, EDITOR)).hasMessage("Tọa độ nơi ở không hợp lệ.");
        assertThatThrownBy(() -> service.create(TRIP_ID, lat91, EDITOR)).hasMessage("Tọa độ nơi ở không hợp lệ.");
        verify(stayRepository, never()).save(any());
    }

    @Test
    @DisplayName("TC-ITIN-059: Chuyến đi đã có 30 nơi ở → thêm nơi ở thứ 31 bị từ chối")
    void thirtyFirstStay_isRejected() {
        existing.addAll(Collections.nCopies(30, new TripStay()));
        assertThatThrownBy(() -> service.create(TRIP_ID, stay("KS", START, END), EDITOR))
                .hasMessage("Chuyến đi đã có quá nhiều nơi ở.");
        verify(stayRepository, never()).save(any());
    }

    @Test
    @DisplayName("TC-ITIN-060 (đơn vị): Người chỉ xem (VIEWER) thêm nơi ở → 403, không lưu")
    void viewer_cannotAddStay() {
        when(accessService.requireEdit(TRIP_ID, "viewer@test.com"))
                .thenThrow(new TripAccessException(HttpStatus.FORBIDDEN, "Bạn chỉ có quyền xem chuyến đi này, không thể chỉnh sửa."));
        assertThatThrownBy(() -> service.create(TRIP_ID, stay("KS", START, END), "viewer@test.com"))
                .extracting("status").isEqualTo(HttpStatus.FORBIDDEN);
        verify(stayRepository, never()).save(any());
    }

    @Test
    @DisplayName("TC-ITIN-061 (đơn vị): Sửa và xóa nơi ở; nơi ở thuộc chuyến khác hoặc không tồn tại → 404")
    void updateDelete_andForeignStay() {
        TripStay own = saved(55L, TRIP_ID);
        StayResponse res = service.update(TRIP_ID, 55L, stay("Khách sạn mới", START, START.plusDays(1)), EDITOR);
        assertThat(res.name()).isEqualTo("Khách sạn mới");
        assertThat(res.nights()).isEqualTo(1);

        service.delete(TRIP_ID, 55L, EDITOR);
        verify(stayRepository).delete(own);
        verify(activityService).log(eq(trip), eq(EDITOR), eq(TripActivityService.STAY_REMOVED), eq("STAY"), eq(55L), any(), any());

        saved(56L, 99L);
        when(stayRepository.findById(57L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.delete(TRIP_ID, 56L, EDITOR))
                .hasMessage("Không tìm thấy nơi ở.").extracting("status").isEqualTo(HttpStatus.NOT_FOUND);
        assertThatThrownBy(() -> service.update(TRIP_ID, 57L, stay("KS", START, END), EDITOR))
                .extracting("status").isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    @DisplayName("TC-ITIN-062: Tên 300 ký tự được cắt còn 255; địa chỉ 600 → 500; ghi chú 2.100 → 2.000 ký tự")
    void longTexts_areTruncated() {
        StayRequest req = new StayRequest(null, "a".repeat(300), "b".repeat(600), null, null, START, END, "c".repeat(2100));
        StayResponse res = service.create(TRIP_ID, req, EDITOR);
        assertThat(res.name()).hasSize(255);
        assertThat(res.address()).hasSize(500);
        assertThat(res.note()).hasSize(2000);
        verify(placeRepository, never()).findById(anyLong());
    }
}
