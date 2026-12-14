package hcmute.edu.vn.backend.ADMIN;

import hcmute.edu.vn.backend.dto.AdminDashboardResponse;
import hcmute.edu.vn.backend.service.AdminDashboardService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Mô-đun ADMIN – kiểm thử tích hợp bảng điều khiển với CSDL MySQL riêng (travelplatform_test, lược đồ sinh từ entity).
 * Hồi quy BUG-16: câu SQL thuần đọc cột partner_submissions.created_at mà entity không ánh xạ → 500.
 */
@SpringBootTest
@ActiveProfiles("test")
class AdminDashboardIntegrationTest {

    @MockitoBean JavaMailSender mailSender;

    @Autowired AdminDashboardService dashboardService;

    @Test
    @DisplayName("TC-ADMIN-015: Bảng điều khiển Admin chạy được trên lược đồ sinh từ entity (14 ngày hoạt động, hàng chờ)")
    void dashboardRunsOnEntitySchema() {
        AdminDashboardResponse res = dashboardService.getDashboard();
        assertThat(res.activity()).hasSize(14);
        assertThat(res.totalUsers()).isGreaterThanOrEqualTo(0);
        assertThat(res.queue()).isNotNull();
    }
}
