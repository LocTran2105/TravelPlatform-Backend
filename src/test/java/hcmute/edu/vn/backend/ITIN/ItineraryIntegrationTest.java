package hcmute.edu.vn.backend.ITIN;

import hcmute.edu.vn.backend.dto.DestinationRequest;
import hcmute.edu.vn.backend.dto.ItineraryOrderRequest;
import hcmute.edu.vn.backend.dto.SignupRequest;
import hcmute.edu.vn.backend.dto.TripInfoRequest;
import hcmute.edu.vn.backend.dto.TripRequest;
import hcmute.edu.vn.backend.service.AuthService;
import hcmute.edu.vn.backend.service.TripDestinationService;
import hcmute.edu.vn.backend.service.TripService;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/**
 * Mô-đun ITIN – kiểm thử tích hợp với CSDL MySQL riêng (travelplatform_test).
 * TC-ITIN-006 (đổi khoảng ngày giữ ngày cũ và điểm đến), TC-ITIN-044 (sắp xếp giữ điểm đến không gửi lên).
 */
@SpringBootTest
@ActiveProfiles("test")
class ItineraryIntegrationTest {

    @MockitoBean JavaMailSender mailSender;

    @Autowired AuthService authService;
    @Autowired TripService tripService;
    @Autowired TripDestinationService destinationService;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void quietMail() {
        when(mailSender.createMimeMessage()).thenReturn(new MimeMessage((Session) null));
    }

    private String newUser() throws Exception {
        String email = "it.itin" + System.nanoTime() + "@test.com";
        SignupRequest req = new SignupRequest();
        req.setEmail(email);
        req.setPassword("Passw0rd!");
        req.setFullName("Nguoi dung kiem thu");
        authService.registerUser(req);
        return email;
    }

    private Long newTrip(String email, LocalDate start, LocalDate end) throws Exception {
        TripRequest req = new TripRequest();
        req.setTitle("Lich trinh kiem thu");
        req.setDestination("Đà Lạt");
        req.setStartDate(start);
        req.setEndDate(end);
        return tripService.createTrip(req, email).getId();
    }

    private Long dayId(Long tripId, int dayNumber) {
        return jdbc.queryForObject("SELECT id FROM trip_days WHERE trip_id = ? AND day_number = ?",
                Long.class, tripId, dayNumber);
    }

    private Long addPin(Long dayId, String name, String email) throws Exception {
        DestinationRequest req = new DestinationRequest();
        req.setPlaceName(name);
        req.setCustomPin(true);
        req.setLatitude(11.94);
        req.setLongitude(108.44);
        return destinationService.addDestinationToDay(dayId, req, email).getId();
    }

    @Test
    @DisplayName("TC-ITIN-006: Đổi 10–12/01 thành 15–18/01 giữ id ngày cũ, đánh lại ngày, thêm ngày 4, điểm đến vẫn ở ngày 2")
    void changeDateRange_keepsDaysAndDestinations() throws Exception {
        String owner = newUser();
        Long tripId = newTrip(owner, LocalDate.of(2027, 1, 10), LocalDate.of(2027, 1, 12));
        Long day1 = dayId(tripId, 1);
        Long day2 = dayId(tripId, 2);
        Long day3 = dayId(tripId, 3);
        Long destId = addPin(day2, "Hồ Xuân Hương", owner);

        tripService.updateTripInfo(tripId,
                new TripInfoRequest(null, null, LocalDate.of(2027, 1, 15), LocalDate.of(2027, 1, 18)), owner);

        List<Map<String, Object>> days = jdbc.queryForList(
                "SELECT id, day_number, day_date FROM trip_days WHERE trip_id = ? ORDER BY day_number", tripId);
        assertThat(days).hasSize(4);
        assertThat(days).extracting(d -> ((Number) d.get("id")).longValue()).startsWith(day1, day2, day3);
        assertThat(days).extracting(d -> ((Date) d.get("day_date")).toLocalDate()).containsExactly(
                LocalDate.of(2027, 1, 15), LocalDate.of(2027, 1, 16),
                LocalDate.of(2027, 1, 17), LocalDate.of(2027, 1, 18));
        assertThat(jdbc.queryForObject("SELECT trip_day_id FROM trip_destinations WHERE id = ?", Long.class, destId))
                .isEqualTo(day2);
        Map<String, Object> trip = jdbc.queryForMap("SELECT start_date, end_date FROM trips WHERE id = ?", tripId);
        assertThat(((Date) trip.get("start_date")).toLocalDate()).isEqualTo(LocalDate.of(2027, 1, 15));
        assertThat(((Date) trip.get("end_date")).toLocalDate()).isEqualTo(LocalDate.of(2027, 1, 18));
    }

    @Test
    @DisplayName("TC-ITIN-044: Ngày có A, B, C; gửi [C, A] → thứ tự C, A, B, không mất B")
    void reorder_keepsLeftovers() throws Exception {
        String owner = newUser();
        Long tripId = newTrip(owner, LocalDate.of(2027, 2, 1), LocalDate.of(2027, 2, 2));
        Long day1 = dayId(tripId, 1);
        Long a = addPin(day1, "A", owner);
        Long b = addPin(day1, "B", owner);
        Long c = addPin(day1, "C", owner);

        destinationService.reorderItinerary(new ItineraryOrderRequest(
                List.of(new ItineraryOrderRequest.DayOrder(day1, List.of(c, a)))), owner);

        List<String> names = jdbc.queryForList(
                "SELECT place_name FROM trip_destinations WHERE trip_day_id = ? ORDER BY order_index", String.class, day1);
        assertThat(names).containsExactly("C", "A", "B");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM trip_destinations WHERE id = ?", Integer.class, b))
                .isEqualTo(1);
    }
}
