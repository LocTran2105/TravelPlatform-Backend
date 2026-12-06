package hcmute.edu.vn.backend.service.itinerary;

import hcmute.edu.vn.backend.dto.ItineraryOptimizationDtos.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Phần chữ do hệ thống sinh trong tối ưu lộ trình / chế độ Đang đi được dịch theo Accept-Language. */
class ItineraryLocalizerTest {

    @AfterEach
    void clear() {
        RequestContextHolder.resetRequestAttributes();
    }

    private static void language(String tag) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Accept-Language", tag);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    }

    private static PlannedStop stop(String name, String purposeLabel, String hours, List<String> reasons, List<String> warnings) {
        return new PlannedStop(1L, name, 11.9, 108.4, 1, "08:00", "08:00", "09:00", null, "08:00 - 09:00", false,
                1.2, 5, 0, "CAFE", purposeLabel, hours, false, reasons, warnings);
    }

    private static OptimizationResponse sample() {
        PlannedStop s = stop("Cà phê", "Cà phê chụp ảnh", "Đóng cửa Thứ 2",
                List.of("Săn mây đẹp nhất lúc bình minh (mặt trời mọc 05:32)", "Đến sớm 15 phút, chờ mở cửa lúc 07:00"),
                List.of("Không kịp giờ mở cửa (Đóng cửa Chủ nhật).", "Lệch khung giờ đẹp (06:00–08:00 hoặc 16:00–18:00) khoảng 50 phút."));
        DayPlan day = new DayPlan(10L, 1, LocalDate.of(2026, 12, 6), "OPTIMIZED", null, true,
                new Anchor("Nơi ở", 11.9, 108.4, "STAY"), null, "07:00", "18:00", "05:32", "17:20", "ESTIMATE",
                List.of(1L), List.of(1L), List.of(s), List.of(new UnplacedStop(2L, "Hồ Xuân Hương", "Chưa có vị trí trên bản đồ, giữ ở cuối ngày.")),
                null, null, "Thứ tự hiện tại đã hợp lý.", List.of("Kết thúc sau nửa đêm."));
        MoveSuggestion move = new MoveSuggestion(1L, "Chợ Đà Lạt", 10L, 1, 11L, 2, 3.4, 12,
                "Gần các điểm của Ngày 2 hơn, bớt khoảng 3.4 km đi lại.");
        return new OptimizationResponse(5L, "sig", "MOTORBIKE", "BALANCED", false, List.of(day), List.of(move));
    }

    @Test
    void dichCauHeThongNhungGiuTenNguoiDungDat() {
        language("en");
        OptimizationResponse result = ItineraryLocalizer.localize(sample());
        DayPlan day = result.days().get(0);
        PlannedStop s = day.stops().get(0);

        assertEquals("Cà phê", s.name(), "tên địa điểm không bị dịch dù trùng một nhãn");
        assertEquals("Nơi ở", day.start().name(), "tên nơi ở do người dùng đặt không bị dịch");
        assertEquals("Hồ Xuân Hương", day.unplaced().get(0).name());

        assertEquals("Photo café", s.purposeLabel());
        assertEquals("Closed Monday", s.hours());
        assertEquals(List.of("Cloud hunting is best at dawn (sunrise 05:32)", "Arrives 15 min early, waits for opening at 07:00"),
                s.reasons());
        assertEquals("Won't make it within opening hours (Closed Sunday).", s.warnings().get(0));
        assertEquals("About 50 min off the best time (06:00–08:00 hoặc 16:00–18:00).", s.warnings().get(1),
                "chữ 'hoặc' do service đổi theo ngôn ngữ, localizer chỉ dịch khung câu");
        assertEquals("No location on the map; kept at the end of the day.", day.unplaced().get(0).reason());
        assertEquals("The current order is already good.", day.summary());
        assertEquals(List.of("Ends after midnight."), day.warnings());
        assertEquals("Closer to Day 2's stops; saves about 3.4 km of travel.", result.moveSuggestions().get(0).reason());
    }

    @Test
    void tiengVietGiuNguyenDoiTuong() {
        language("vi");
        OptimizationResponse original = sample();
        assertSame(original, ItineraryLocalizer.localize(original));
    }

    @Test
    void cheDoDangDi() {
        language("en");
        PlannedStop next = stop("Đồi chè Cầu Đất", "Săn mây", null, List.of(), List.of());
        Replan replan = new Replan(List.of(1L), List.of(next), null, null, "18:00", "17:30", 30,
                "Đổi thứ tự giúp bớt 1,2 km.", Map.of());
        TodayResponse today = new TodayResponse(5L, "ACTIVE", null, "09:00", true, 10L, 1, null, null,
                new Anchor("Vị trí của bạn", 11.9, 108.4, "CURRENT"), new Anchor("Vị trí của bạn", 11.9, 108.4, "STAY"),
                0, 1, List.of(), next, null, List.of(next), List.of(), "17:30", 45, 1, true, replan, "ESTIMATE", "sig",
                List.of("Theo nhịp hiện tại, bạn về muộn hơn dự kiến khoảng 45 phút.", "Có 1 điểm sẽ không kịp giờ đã đặt.",
                        "Bạn đang cách khu vực lịch trình khoảng 120 km nên giờ đến được tính từ điểm đầu tiên."),
                List.of());

        TodayResponse result = ItineraryLocalizer.localize(today);
        assertEquals("Your location", result.origin().name());
        assertEquals("Vị trí của bạn", result.end().name(), "nơi ở do người dùng đặt tên giữ nguyên");
        assertEquals("Cloud hunting", result.next().purposeLabel());
        assertEquals("Đồi chè Cầu Đất", result.next().name());
        assertEquals(List.of("At the current pace, you'll finish about 45 min later than planned.",
                "1 stop will miss its set time.",
                "You are about 120 km from the itinerary area, so arrival times are calculated from the first stop."),
                result.warnings());

        TodayResponse empty = new TodayResponse(5L, "BEFORE_TRIP", "Còn 3 ngày nữa là tới chuyến đi.", "09:00", false,
                null, null, null, 3, null, null, 0, 0, List.of(), null, null, List.of(), List.of(), null, 0, 0, false,
                null, null, "sig", List.of(), List.of());
        assertEquals("3 days until the trip.", ItineraryLocalizer.localize(empty).message());
    }
}
