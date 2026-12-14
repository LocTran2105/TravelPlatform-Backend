package hcmute.edu.vn.backend.service.itinerary;

import hcmute.edu.vn.backend.dto.ItineraryOptimizationDtos.ApplyDay;
import hcmute.edu.vn.backend.dto.ItineraryOptimizationDtos.ApplyRequest;
import hcmute.edu.vn.backend.dto.ItineraryOptimizationDtos.DayPlan;
import hcmute.edu.vn.backend.dto.ItineraryOptimizationDtos.OptimizeRequest;
import hcmute.edu.vn.backend.entity.Trip;
import hcmute.edu.vn.backend.entity.TripDay;
import hcmute.edu.vn.backend.entity.TripDestination;
import hcmute.edu.vn.backend.repository.PartnerBusinessHoursRepository;
import hcmute.edu.vn.backend.repository.PartnerBusinessSpecialHourRepository;
import hcmute.edu.vn.backend.repository.TripDestinationRepository;
import hcmute.edu.vn.backend.service.TripAccessException;
import hcmute.edu.vn.backend.service.TripAccessService;
import hcmute.edu.vn.backend.service.TripActivityService;
import hcmute.edu.vn.backend.service.TripStayService;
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
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Mô-đun ROUTE – tối ưu lộ trình trong ngày và áp dụng kết quả (ItineraryOptimizationService; AC-ROUTE-01, AC-ROUTE-02).
 * Ma trận di chuyển dùng bản ước lượng theo đường chim bay (không gọi Google Maps).
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ItineraryOptimizationServiceTest {

    private static final String OWNER = "owner@test.com";
    private static final String VIEWER = "viewer@test.com";

    @Mock TripAccessService accessService;
    @Mock TripStayService stayService;
    @Mock TripActivityService activityService;
    @Mock TripDestinationRepository destinationRepository;
    @Mock PartnerBusinessHoursRepository hoursRepository;
    @Mock PartnerBusinessSpecialHourRepository specialHoursRepository;
    @Mock TravelMatrixService travelMatrixService;

    @InjectMocks ItineraryOptimizationService service;

    private Trip trip;
    private TripDay day1;

    @BeforeEach
    void setUp() {
        trip = new Trip();
        trip.setId(10L);
        trip.setStartDate(LocalDate.of(2027, 3, 10));
        trip.setEndDate(LocalDate.of(2027, 3, 11));
        day1 = day(100L, 1);
        trip.setTripDays(new ArrayList<>(List.of(day1, day(101L, 2))));
        when(accessService.requireMember(10L, OWNER)).thenReturn(trip);
        when(accessService.requireEdit(10L, OWNER)).thenReturn(trip);
        when(accessService.requireEdit(10L, VIEWER))
                .thenThrow(new TripAccessException(HttpStatus.FORBIDDEN, "Bạn chỉ có quyền xem chuyến đi này."));
        when(accessService.requireMember(10L, "stranger@test.com"))
                .thenThrow(new TripAccessException(HttpStatus.FORBIDDEN, "Bạn không phải thành viên."));
        when(stayService.staysOf(10L)).thenReturn(List.of());
        when(travelMatrixService.compute(anyList(), anyString()))
                .thenAnswer(inv -> EstimatedTravelMatrix.compute(inv.getArgument(0), inv.getArgument(1)));
    }

    private static TripDay day(long id, int number) {
        TripDay d = new TripDay();
        d.setId(id);
        d.setDayNumber(number);
        d.setDestinations(new ArrayList<>());
        return d;
    }

    private static TripDestination dest(TripDay day, long id, int order, String name, Double lat, Double lng) {
        TripDestination d = new TripDestination();
        d.setId(id);
        d.setTripDay(day);
        d.setOrderIndex(order);
        d.setPlaceName(name);
        d.setItemType("ATTRACTION");
        d.setLatitude(lat == null ? null : BigDecimal.valueOf(lat));
        d.setLongitude(lng == null ? null : BigDecimal.valueOf(lng));
        day.getDestinations().add(d);
        return d;
    }

    /** Thứ tự hiện tại đi zíc-zắc: Tây → Đông → sát điểm Tây → Đông xa (Đà Lạt). */
    private void zigzagDay() {
        dest(day1, 1, 0, "Hồ Tuyền Lâm", 11.890, 108.420);
        dest(day1, 2, 1, "Đồi chè Cầu Đất", 11.900, 108.560);
        dest(day1, 3, 2, "Thiền viện Trúc Lâm", 11.893, 108.430);
        dest(day1, 4, 3, "Làng Cù Lần", 11.905, 108.570);
    }

    @Test
    @DisplayName("TC-ROUTE-001 (đơn vị): Ngày đi zíc-zắc → đề xuất thứ tự mới (OPTIMIZED), quãng đường sau ngắn hơn trước; mặc định xe máy, nhịp vừa")
    void optimize_zigzag() {
        zigzagDay();
        var res = service.optimize(10L, new OptimizeRequest(List.of(100L), null, null), OWNER);

        assertThat(res.transport()).isEqualTo("MOTORBIKE");
        assertThat(res.intensity()).isEqualTo("BALANCED");
        assertThat(res.signature()).isNotBlank();
        assertThat(res.days()).hasSize(1);
        DayPlan plan = res.days().get(0);
        assertThat(plan.status()).isEqualTo(ItineraryOptimizationService.STATUS_OPTIMIZED);
        assertThat(plan.changed()).isTrue();
        assertThat(plan.currentOrder()).containsExactly(1L, 2L, 3L, 4L);
        assertThat(plan.proposedOrder()).containsExactlyInAnyOrder(1L, 2L, 3L, 4L);
        // Hai điểm phía Tây phải đi liền nhau, hai điểm phía Đông cũng vậy.
        int i1 = plan.proposedOrder().indexOf(1L), i3 = plan.proposedOrder().indexOf(3L);
        assertThat(Math.abs(i1 - i3)).isEqualTo(1);
        assertThat(plan.after().distanceKm()).isLessThan(plan.before().distanceKm());
        assertThat(plan.stops()).hasSize(4);
    }

    @Test
    @DisplayName("TC-ROUTE-002: Ngày trống → SKIPPED; điểm chưa có tọa độ giữ cuối ngày; ngày 16 điểm → SKIPPED, yêu cầu chia bớt")
    void optimize_skips() {
        DayPlan empty = service.optimize(10L, new OptimizeRequest(List.of(100L), "car", "relax"), OWNER).days().get(0);
        assertThat(empty.status()).isEqualTo(ItineraryOptimizationService.STATUS_SKIPPED);
        assertThat(empty.message()).isEqualTo("Ngày này chưa có địa điểm.");

        zigzagDay();
        dest(day1, 5, 4, "Quán chưa ghim", null, null);
        DayPlan withUnplaced = service.optimize(10L, new OptimizeRequest(List.of(100L), null, null), OWNER).days().get(0);
        assertThat(withUnplaced.unplaced()).extracting(u -> u.destinationId()).containsExactly(5L);
        assertThat(withUnplaced.proposedOrder()).last().isEqualTo(5L);

        TripDay crowded = trip.getTripDays().get(1);
        for (int i = 0; i < 16; i++) dest(crowded, 200 + i, i, "Điểm " + i, 11.9 + i * 0.001, 108.4 + i * 0.001);
        DayPlan tooMany = service.optimize(10L, new OptimizeRequest(List.of(101L), null, null), OWNER).days().get(0);
        assertThat(tooMany.status()).isEqualTo(ItineraryOptimizationService.STATUS_SKIPPED);
        assertThat(tooMany.message()).contains("hơn 15 địa điểm");
    }

    @Test
    @DisplayName("TC-ROUTE-003: Người ngoài chuyến đi không tối ưu được; người chỉ xem không áp dụng được (403)")
    void access() {
        assertThatThrownBy(() -> service.optimize(10L, null, "stranger@test.com")).isInstanceOf(TripAccessException.class);
        assertThatThrownBy(() -> service.apply(10L, new ApplyRequest("x", List.of()), VIEWER))
                .isInstanceOf(TripAccessException.class).hasMessageContaining("chỉ có quyền xem");
    }

    @Test
    @DisplayName("TC-ROUTE-004 (đơn vị): Áp dụng đúng chữ ký → đổi thứ tự, chỉ điền giờ cho điểm còn trống, ghi lịch sử")
    void apply_valid() {
        zigzagDay();
        day1.getDestinations().get(1).setTimeRange("09:00 - 10:00");
        String signature = service.optimize(10L, null, OWNER).signature();

        var res = service.apply(10L, new ApplyRequest(signature, List.of(new ApplyDay(100L, List.of(1L, 3L, 2L, 4L),
                Map.of(1L, "08:00 - 09:00", 2L, "11:00 - 12:00", 3L, "sai định dạng")))), OWNER);

        assertThat(res.daysUpdated()).isEqualTo(1);
        assertThat(res.timesFilled()).isEqualTo(1);
        List<TripDestination> d = day1.getDestinations();
        assertThat(d.get(0).getOrderIndex()).isEqualTo(0);
        assertThat(d.get(2).getOrderIndex()).isEqualTo(1);
        assertThat(d.get(1).getOrderIndex()).isEqualTo(2);
        assertThat(d.get(0).getTimeRange()).isEqualTo("08:00 - 09:00");
        assertThat(d.get(1).getTimeRange()).isEqualTo("09:00 - 10:00");
        assertThat(d.get(2).getTimeRange()).isNull();
        verify(activityService).logCoalesced(eq(trip), eq(OWNER), eq(TripActivityService.ITINERARY_OPTIMIZED),
                eq("TRIP"), eq(10L), any(), eq("Day 1"));
    }

    @Test
    @DisplayName("TC-ROUTE-005: Áp dụng khi lịch trình vừa đổi (chữ ký cũ / thiếu điểm) → 409; ngày lạ → 400; danh sách rỗng → 400")
    void apply_conflicts() {
        zigzagDay();
        String signature = service.optimize(10L, null, OWNER).signature();

        assertThatThrownBy(() -> service.apply(10L, new ApplyRequest("cu", List.of(new ApplyDay(100L, List.of(1L, 2L, 3L, 4L), null))), OWNER))
                .isInstanceOf(TripAccessException.class)
                .satisfies(e -> assertThat(((TripAccessException) e).getStatus()).isEqualTo(HttpStatus.CONFLICT));
        assertThatThrownBy(() -> service.apply(10L, new ApplyRequest(signature, List.of(new ApplyDay(100L, List.of(1L, 2L, 3L), null))), OWNER))
                .satisfies(e -> assertThat(((TripAccessException) e).getStatus()).isEqualTo(HttpStatus.CONFLICT));
        assertThatThrownBy(() -> service.apply(10L, new ApplyRequest(signature, List.of(new ApplyDay(999L, List.of(), null))), OWNER))
                .hasMessage("Ngày không thuộc chuyến đi này.");
        assertThatThrownBy(() -> service.apply(10L, new ApplyRequest(signature, List.of()), OWNER))
                .hasMessage("Thiếu lịch trình cần áp dụng.");
        verify(destinationRepository, never()).flush();

        // Một thành viên khác vừa đặt giờ cho một điểm → chữ ký đổi.
        day1.getDestinations().get(0).setTimeRange("07:00 - 08:00");
        assertThatThrownBy(() -> service.apply(10L, new ApplyRequest(signature, List.of(new ApplyDay(100L, List.of(1L, 2L, 3L, 4L), null))), OWNER))
                .hasMessageContaining("vừa được thay đổi");
    }
}
