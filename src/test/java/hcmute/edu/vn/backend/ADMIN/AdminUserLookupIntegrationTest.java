package hcmute.edu.vn.backend.ADMIN;

import hcmute.edu.vn.backend.dto.AdminUserDtos.Detail;
import hcmute.edu.vn.backend.dto.AdminUserResponse;
import hcmute.edu.vn.backend.dto.AdminUserStatusRequest;
import hcmute.edu.vn.backend.dto.SignupRequest;
import hcmute.edu.vn.backend.service.AdminUserService;
import hcmute.edu.vn.backend.service.AuthService;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Page;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.NoSuchElementException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

/**
 * Mô-đun ADMIN – kiểm thử tích hợp tra cứu người dùng (lọc, tìm kiếm, xem chi tiết) với CSDL MySQL riêng
 * (travelplatform_test, lược đồ sinh từ entity). Truy vấn chi tiết dùng SQL thuần trên nhiều bảng nên cần chạy trên CSDL thật.
 */
@SpringBootTest
@ActiveProfiles("test")
class AdminUserLookupIntegrationTest {

    @MockitoBean JavaMailSender mailSender;

    @Autowired AuthService authService;
    @Autowired AdminUserService adminUserService;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void quietMail() {
        when(mailSender.createMimeMessage()).thenReturn(new MimeMessage((Session) null));
    }

    private String newUser(String prefix, String fullName, String role, boolean verified) throws Exception {
        String email = prefix + System.nanoTime() + "@test.com";
        SignupRequest req = new SignupRequest();
        req.setEmail(email);
        req.setPassword("Passw0rd!");
        req.setFullName(fullName);
        authService.registerUser(req);
        jdbc.update("UPDATE users SET role = ?, status = 'ACTIVE', email_verified = ? WHERE email = ?", role, verified, email);
        return email;
    }

    private Long idOf(String email) {
        return jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
    }

    @Test
    @DisplayName("TC-ADMIN-016: Tra cứu người dùng: tìm theo email/họ tên không phân biệt hoa thường, lọc vai trò/trạng thái/xác minh; biên phân trang size 1 và 100 hợp lệ, size 0/101 và page -1 → từ chối")
    void searchAndFilterUsers() throws Exception {
        String tag = "lk" + System.nanoTime();
        String t1 = newUser("it.lk.a.", "Khách " + tag + " Một", "ROLE_TRAVELLER", true);
        String t2 = newUser("it.lk.b.", "Khách " + tag + " Hai", "ROLE_TRAVELLER", false);
        String p1 = newUser("it.lk.c.", "Đối tác " + tag, "ROLE_PARTNER", true);

        Page<AdminUserResponse> byName = adminUserService.getUsers(null, null, null, tag.toUpperCase(), 0, 20);
        assertThat(byName.getContent()).extracting(AdminUserResponse::email).containsExactlyInAnyOrder(t1, t2, p1);
        assertThat(byName.getContent()).allSatisfy(u -> assertThat(u.email()).isNotNull());

        Page<AdminUserResponse> byEmail = adminUserService.getUsers(null, null, null, "  " + t2.substring(0, 12) + " ", 0, 20);
        assertThat(byEmail.getContent()).extracting(AdminUserResponse::email).contains(t2);

        assertThat(adminUserService.getUsers("role_partner", null, null, tag, 0, 20).getContent())
                .extracting(AdminUserResponse::email).containsExactly(p1);
        assertThat(adminUserService.getUsers("ROLE_TRAVELLER", "active", false, tag, 0, 20).getContent())
                .extracting(AdminUserResponse::email).containsExactly(t2);

        Page<AdminUserResponse> paged = adminUserService.getUsers(null, null, null, tag, 1, 2);
        assertThat(paged.getTotalElements()).isEqualTo(3);
        assertThat(paged.getContent()).hasSize(1);

        // Biên phân trang: size 1 và 100 hợp lệ; page -1, size 0 và size 101 bị từ chối.
        assertThat(adminUserService.getUsers(null, null, null, tag, 0, 1).getContent()).hasSize(1);
        assertThat(adminUserService.getUsers(null, null, null, tag, 0, 100).getContent()).hasSize(3);
        assertThatThrownBy(() -> adminUserService.getUsers(null, null, null, null, 0, 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> adminUserService.getUsers(null, null, null, null, -1, 20))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> adminUserService.getUsers(null, null, null, null, 0, 101))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("TC-ADMIN-017: Xem chi tiết người dùng chạy được trên lược đồ sinh từ entity: hoạt động, đơn gần nhất, lịch sử khóa/mở kèm tên Admin; id không tồn tại → 404")
    void userDetailRunsOnEntitySchema() throws Exception {
        String admin = newUser("it.lk.ad.", "Quản trị " + System.nanoTime(), "ROLE_ADMIN", true);
        String target = newUser("it.lk.t.", "Người bị khóa", "ROLE_TRAVELLER", true);
        Long targetId = idOf(target);

        adminUserService.updateStatus(targetId, new AdminUserStatusRequest("LOCKED", "Spam nhiều lần"), admin);

        Detail d = adminUserService.getDetail(targetId);
        assertThat(d.user().status()).isEqualTo("LOCKED");
        assertThat(d.user().lockedReason()).isEqualTo("Spam nhiều lần");
        assertThat(d.lockedByName()).startsWith("Quản trị");
        assertThat(d.activity()).isNotNull();
        assertThat(d.activity().tripsOwned()).isZero();
        assertThat(d.partnerApplication()).isNull();
        assertThat(d.moderatorApplication()).isNull();
        assertThat(d.history()).isNotEmpty();
        assertThat(d.history().get(0).action()).isEqualTo(AdminUserService.ACTION_STATUS);
        assertThat(d.history().get(0).actorName()).startsWith("Quản trị");

        assertThatThrownBy(() -> adminUserService.getDetail(Long.MAX_VALUE))
                .isInstanceOf(NoSuchElementException.class);
    }
}
