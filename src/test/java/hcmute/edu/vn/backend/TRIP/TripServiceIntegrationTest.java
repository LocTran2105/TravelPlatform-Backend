package hcmute.edu.vn.backend.TRIP;

import hcmute.edu.vn.backend.dto.SignupRequest;
import hcmute.edu.vn.backend.dto.TripRequest;
import hcmute.edu.vn.backend.entity.Trip;
import hcmute.edu.vn.backend.service.AuthService;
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
 * Mô-đun TRIP – kiểm thử tích hợp TripService với CSDL MySQL riêng (travelplatform_test).
 * TC-TRIP-004 (tạo chuyến đi lưu chủ là OWNER, đủ số ngày) và TC-TRIP-027 (xóa chuyến đi xóa luôn ngày, thành viên).
 * Kiểm tra trực tiếp các bảng trips, trip_days, trip_members bằng JdbcTemplate.
 */
@SpringBootTest
@ActiveProfiles("test")
class TripServiceIntegrationTest {

    @MockitoBean
    JavaMailSender mailSender;

    @Autowired AuthService authService;
    @Autowired TripService tripService;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void quietMail() {
        when(mailSender.createMimeMessage()).thenReturn(new MimeMessage((Session) null));
    }

    /** Tạo một tài khoản mới qua AuthService (như người dùng thật đăng ký), trả về email. */
    private String newUser() throws Exception {
        String email = "it.trip" + System.nanoTime() + "@test.com";
        SignupRequest req = new SignupRequest();
        req.setEmail(email);
        req.setPassword("Passw0rd!");
        req.setFullName("Nguoi dung kiem thu");
        authService.registerUser(req);
        return email;
    }

    /** Tạo chuyến đi 3 ngày 10 → 12/01/2027 cho người dùng có email cho trước. */
    private Long createThreeDayTrip(String email) throws Exception {
        TripRequest req = new TripRequest();
        req.setTitle("Da Lat 3N2D");
        req.setDestination("Đà Lạt");
        req.setStartDate(LocalDate.of(2027, 1, 10));
        req.setEndDate(LocalDate.of(2027, 1, 12));
        Trip trip = tripService.createTrip(req, email);
        return trip.getId();
    }

    private Long userId(String email) {
        return jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
    }

    private int count(String table, Long tripId) {
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE trip_id = ?", Integer.class, tripId);
        return n == null ? 0 : n;
    }

    @Test
    @DisplayName("TC-TRIP-004: Tạo chuyến đi lưu chủ là thành viên OWNER duy nhất và đủ 3 ngày liên tiếp")
    void createTrip_savesOwnerMemberAndDays() throws Exception {
        String email = newUser();
        Long tripId = createThreeDayTrip(email);

        // trip_members: đúng 1 dòng, là chủ, vai trò OWNER, đã chấp nhận
        List<Map<String, Object>> members =
                jdbc.queryForList("SELECT user_id, role, status FROM trip_members WHERE trip_id = ?", tripId);
        assertThat(members).hasSize(1);
        assertThat(((Number) members.get(0).get("user_id")).longValue()).isEqualTo(userId(email));
        assertThat(members.get(0).get("role")).isEqualTo("OWNER");
        assertThat(members.get(0).get("status")).isEqualTo("ACCEPTED");

        // trip_days: 3 dòng, day_number 1–3 ứng với 10, 11, 12/01/2027
        List<Map<String, Object>> days = jdbc.queryForList(
                "SELECT day_number, day_date FROM trip_days WHERE trip_id = ? ORDER BY day_number", tripId);
        assertThat(days).hasSize(3);
        for (int i = 0; i < 3; i++) {
            assertThat(((Number) days.get(i).get("day_number")).intValue()).isEqualTo(i + 1);
            assertThat(((Date) days.get(i).get("day_date")).toLocalDate()).isEqualTo(LocalDate.of(2027, 1, 10 + i));
        }

        // trips: chủ chuyến đi đúng người tạo, mặc định PRIVATE, 1 thành viên
        Map<String, Object> trip = jdbc.queryForMap(
                "SELECT user_id, visibility, member_count FROM trips WHERE id = ?", tripId);
        assertThat(((Number) trip.get("user_id")).longValue()).isEqualTo(userId(email));
        assertThat(trip.get("visibility")).isEqualTo("PRIVATE");
        assertThat(((Number) trip.get("member_count")).intValue()).isEqualTo(1);
    }

    @Test
    @DisplayName("TC-TRIP-027: Xóa chuyến đi xóa luôn các ngày và thành viên của nó")
    void deleteTrip_removesDaysAndMembers() throws Exception {
        String email = newUser();
        Long tripId = createThreeDayTrip(email);
        assertThat(count("trip_days", tripId)).isEqualTo(3);     // có dữ liệu trước khi xóa
        assertThat(count("trip_members", tripId)).isEqualTo(1);

        tripService.deleteTrip(tripId, email);

        Integer trips = jdbc.queryForObject("SELECT COUNT(*) FROM trips WHERE id = ?", Integer.class, tripId);
        assertThat(trips).isZero();
        assertThat(count("trip_days", tripId)).isZero();          // không còn ngày mồ côi
        assertThat(count("trip_members", tripId)).isZero();       // không còn thành viên mồ côi
    }
}