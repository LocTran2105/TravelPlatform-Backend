package hcmute.edu.vn.backend.PART;

import hcmute.edu.vn.backend.dto.PartnerBusinessRequest;
import hcmute.edu.vn.backend.dto.PartnerDashboardResponse;
import hcmute.edu.vn.backend.dto.SignupRequest;
import hcmute.edu.vn.backend.entity.PartnerAuditLog;
import hcmute.edu.vn.backend.entity.PartnerBusiness;
import hcmute.edu.vn.backend.entity.PartnerProfile;
import hcmute.edu.vn.backend.repository.PartnerProfileRepository;
import hcmute.edu.vn.backend.repository.UserRepository;
import hcmute.edu.vn.backend.service.AuthService;
import hcmute.edu.vn.backend.service.PartnerAuditService;
import hcmute.edu.vn.backend.service.PartnerBusinessService;
import hcmute.edu.vn.backend.service.PartnerDashboardService;
import hcmute.edu.vn.backend.service.PartnerSubmissionService;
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

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

/**
 * Mô-đun PART – kiểm thử tích hợp bảng điều khiển và nhật ký thay đổi của đối tác với CSDL MySQL riêng
 * (travelplatform_test, lược đồ sinh từ entity – giống môi trường kiểm thử API).
 */
@SpringBootTest
@ActiveProfiles("test")
class PartnerDashboardIntegrationTest {

    @MockitoBean JavaMailSender mailSender;

    @Autowired AuthService authService;
    @Autowired UserRepository userRepository;
    @Autowired PartnerProfileRepository partnerProfileRepository;
    @Autowired PartnerBusinessService businessService;
    @Autowired PartnerSubmissionService submissionService;
    @Autowired PartnerDashboardService dashboardService;
    @Autowired PartnerAuditService auditService;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void quietMail() {
        when(mailSender.createMimeMessage()).thenReturn(new MimeMessage((Session) null));
    }

    /** Tạo tài khoản đối tác đang hoạt động, hồ sơ đối tác đã duyệt; trả về email. */
    private String newApprovedPartner(String prefix) throws Exception {
        String email = prefix + System.nanoTime() + "@test.com";
        SignupRequest req = new SignupRequest();
        req.setEmail(email);
        req.setPassword("Passw0rd!");
        req.setFullName("Doi tac " + prefix);
        authService.registerUser(req);
        jdbc.update("UPDATE users SET role = 'ROLE_PARTNER', status = 'ACTIVE' WHERE email = ?", email);

        PartnerProfile profile = new PartnerProfile();
        profile.setUser(userRepository.findByEmail(email).orElseThrow());
        profile.setDisplayName("Đối tác " + prefix);
        profile.setVerificationStatus("APPROVED");
        partnerProfileRepository.save(profile);
        return email;
    }

    private PartnerBusiness newBusiness(String email, String name) {
        PartnerBusinessRequest r = new PartnerBusinessRequest();
        r.setName(name);
        r.setBusinessType("cafe");
        r.setAddress("1 Trần Phú");
        r.setCity("Nha Trang");
        r.setLatitude(new BigDecimal("12.24"));
        r.setLongitude(new BigDecimal("109.19"));
        r.setPhoneNumber("0901234567");
        return businessService.create(r, email);
    }

    @Test
    @DisplayName("TC-PART-038: Bảng điều khiển đối tác chạy được trên lược đồ sinh từ entity: đếm cơ sở, yêu cầu chờ duyệt, lần gửi gần nhất")
    void partnerDashboardRunsOnEntitySchema() throws Exception {
        String email = newApprovedPartner("it.pd.");
        PartnerBusiness draft = newBusiness(email, "Quán nháp " + System.nanoTime());
        PartnerBusiness submitted = newBusiness(email, "Quán gửi duyệt " + System.nanoTime());
        submissionService.submitBusiness(submitted.getId(), email);

        PartnerDashboardResponse d = dashboardService.getDashboard(email);

        assertThat(d.getTotalBusinesses()).isEqualTo(2);
        assertThat(d.getBusinessesPendingReview()).isEqualTo(1);
        assertThat(d.getPendingSubmissions()).isEqualTo(1);
        assertThat(d.getPublishedBusinesses()).isZero();
        assertThat(d.getRecentSubmissions()).hasSize(1);
        PartnerDashboardResponse.RecentSubmission last = d.getRecentSubmissions().get(0);
        assertThat(last.businessId()).isEqualTo(submitted.getId());
        assertThat(last.status()).isEqualTo("PENDING");
        assertThat(last.at()).isNotBlank();
        assertThat(d.getBusinesses()).extracting(PartnerDashboardResponse.BusinessSummary::id)
                .containsExactlyInAnyOrder(draft.getId(), submitted.getId());
        PartnerDashboardResponse.BusinessSummary s = d.getBusinesses().stream()
                .filter(b -> b.id().equals(submitted.getId())).findFirst().orElseThrow();
        assertThat(s.lastSubmissionStatus()).isEqualTo("PENDING");
        assertThat(s.hasContact()).isTrue();
    }

    @Test
    @DisplayName("TC-PART-039: Nhật ký thay đổi của cơ sở: chủ cơ sở xem được các thao tác (kèm dữ liệu trước/sau dạng JSON); đối tác khác → từ chối")
    void auditLogIsVisibleToOwnerOnly() throws Exception {
        String owner = newApprovedPartner("it.pa.");
        String other = newApprovedPartner("it.pb.");
        PartnerBusiness biz = newBusiness(owner, "Quán nhật ký " + System.nanoTime());
        auditService.log(owner, biz.getId(), "UPDATE", "BUSINESS", biz.getId(), "tên cũ", "tên mới");

        List<PartnerAuditLog> logs = auditService.getBusinessLogs(biz.getId(), owner);

        assertThat(logs).extracting(PartnerAuditLog::getAction).contains("CREATE", "UPDATE");
        PartnerAuditLog update = logs.stream().filter(l -> "UPDATE".equals(l.getAction())).findFirst().orElseThrow();
        assertThat(update.getEntityType()).isEqualTo("BUSINESS");
        assertThat(update.getBeforeData()).isEqualTo("\"tên cũ\"");
        assertThat(update.getAfterData()).isEqualTo("\"tên mới\"");

        assertThatThrownBy(() -> auditService.getBusinessLogs(biz.getId(), other))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("không có quyền quản lý");
    }
}
