package hcmute.edu.vn.backend.RECRUIT;

import hcmute.edu.vn.backend.dto.SignupRequest;
import hcmute.edu.vn.backend.service.AuthService;
import hcmute.edu.vn.backend.service.NotificationWriter;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/**
 * Mô-đun RECRUIT – kiểm thử tích hợp thông báo bài tuyển kiểm duyệt viên với CSDL MySQL riêng (travelplatform_test).
 * Hồi quy BUG-17: câu INSERT … SELECT … ON DUPLICATE KEY UPDATE id = id bị MySQL từ chối vì cột id mơ hồ
 * (notifications.id hay users.id), nên đăng bài tuyển không tạo được thông báo nào.
 */
@SpringBootTest
@ActiveProfiles("test")
class RecruitmentNotificationIntegrationTest {

    @MockitoBean JavaMailSender mailSender;

    @Autowired AuthService authService;
    @Autowired NotificationWriter notificationWriter;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void quietMail() {
        when(mailSender.createMimeMessage()).thenReturn(new MimeMessage((Session) null));
    }

    private Long newUser(String prefix, String role, String status) throws Exception {
        String email = prefix + System.nanoTime() + "@test.com";
        SignupRequest req = new SignupRequest();
        req.setEmail(email);
        req.setPassword("Passw0rd!");
        req.setFullName("Nguoi dung " + prefix);
        authService.registerUser(req);
        jdbc.update("UPDATE users SET role = ?, status = ? WHERE email = ?", role, status, email);
        return jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
    }

    private int count(Long recipientId, String dedupeKey) {
        Integer n = jdbc.queryForObject(
                "SELECT COUNT(*) FROM notifications WHERE recipient_id = ? AND dedupe_key = ?",
                Integer.class, recipientId, dedupeKey);
        return n == null ? 0 : n;
    }

    @Test
    @DisplayName("TC-RECRUIT-022: Đăng bài tuyển → mỗi Traveller đang hoạt động nhận đúng 1 thông báo (gọi lại không trùng); KDV và tài khoản khóa không nhận")
    void recruitmentBroadcastReachesActiveTravellersOnce() throws Exception {
        Long traveller = newUser("it.rc.t", "ROLE_TRAVELLER", "ACTIVE");
        Long locked = newUser("it.rc.l", "ROLE_TRAVELLER", "LOCKED");
        Long moderator = newUser("it.rc.m", "ROLE_MODERATOR", "ACTIVE");
        long recruitmentId = 900_000L + (System.nanoTime() % 100_000L);
        String key = "RC:" + recruitmentId;

        notificationWriter.moderatorRecruitmentPublished(recruitmentId, "Tuyển kiểm duyệt viên");
        notificationWriter.moderatorRecruitmentPublished(recruitmentId, "Tuyển kiểm duyệt viên");

        assertThat(count(traveller, key)).isEqualTo(1);
        assertThat(count(locked, key)).isZero();
        assertThat(count(moderator, key)).isZero();
    }
}
