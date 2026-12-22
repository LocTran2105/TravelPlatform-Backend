package hcmute.edu.vn.backend.service;

import hcmute.edu.vn.backend.dto.PartnerApplicationRequest;
import hcmute.edu.vn.backend.entity.PartnerApplication;
import hcmute.edu.vn.backend.entity.PartnerProfile;
import hcmute.edu.vn.backend.entity.User;
import hcmute.edu.vn.backend.repository.PartnerApplicationRepository;
import hcmute.edu.vn.backend.repository.PartnerProfileRepository;
import hcmute.edu.vn.backend.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.Duration;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Mô-đun PART – đăng ký trở thành đối tác và Admin duyệt đơn (AC-PART-01, AC-PART-02).
 * Gồm PartnerApplicationService, AdminPartnerApplicationService và PartnerAccessService.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PartnerOnboardingServiceTest {

    private static final String TRAVELLER = "user.a@test.com";
    private static final String ADMIN = "admin@test.com";

    @Mock PartnerApplicationRepository applicationRepository;
    @Mock PartnerProfileRepository partnerProfileRepository;
    @Mock UserRepository userRepository;
    @Mock PartnerAuditService auditService;

    @InjectMocks PartnerApplicationService applicationService;
    @InjectMocks AdminPartnerApplicationService adminService;
    @InjectMocks PartnerAccessService accessService;

    private User traveller, admin;

    private static User user(long id, String email, String role) {
        User u = new User();
        u.setId(id);
        u.setEmail(email);
        u.setFullName("User " + id);
        u.setRole(role);
        u.setStatus("ACTIVE");
        return u;
    }

    @BeforeEach
    void setUp() {
        traveller = user(1L, TRAVELLER, "ROLE_TRAVELLER");
        admin = user(9L, ADMIN, "ROLE_ADMIN");
        when(userRepository.findByEmail(TRAVELLER)).thenReturn(Optional.of(traveller));
        when(userRepository.findByEmail(ADMIN)).thenReturn(Optional.of(admin));
        when(applicationRepository.save(any(PartnerApplication.class))).thenAnswer(inv -> {
            PartnerApplication a = inv.getArgument(0);
            if (a.getId() == null) a.setId(70L);
            return a;
        });
    }

    private static PartnerApplicationRequest validRequest() {
        PartnerApplicationRequest r = new PartnerApplicationRequest();
        r.setDisplayName("  Homestay Đồi Thông ");
        r.setLegalName("Hộ kinh doanh Đồi Thông");
        r.setTaxCode("0312 345 678");
        r.setContactPerson("Nguyễn Văn A");
        r.setContactEmail("lienhe@doithong.vn");
        r.setContactPhone("0901.234.567");
        r.setBusinessAddress("12 Trần Phú, Đà Lạt");
        return r;
    }

    private PartnerApplication pendingApplication() {
        PartnerApplication a = new PartnerApplication();
        a.setId(70L);
        a.setUser(traveller);
        a.setDisplayName("Homestay Đồi Thông");
        a.setTaxCode("0312345678");
        a.setVerificationStatus("PENDING");
        when(applicationRepository.findByIdForReview(70L)).thenReturn(Optional.of(a));
        return a;
    }

    // ---------- Gửi đơn ----------

    @Test
    @DisplayName("TC-PART-001 (đơn vị): Traveller gửi đơn hợp lệ → PENDING; mã số thuế và số điện thoại được chuẩn hóa, ghi audit")
    void apply_valid() {
        PartnerApplication saved = applicationService.apply(validRequest(), TRAVELLER);
        assertThat(saved.getVerificationStatus()).isEqualTo("PENDING");
        assertThat(saved.getDisplayName()).isEqualTo("Homestay Đồi Thông");
        assertThat(saved.getTaxCode()).isEqualTo("0312345678");
        assertThat(saved.getContactPhone()).isEqualTo("0901234567");
        verify(auditService).log(eq(TRAVELLER), isNull(), eq("SUBMIT_PARTNER_APPLICATION"),
                eq("PARTNER_APPLICATION"), eq(70L), isNull(), eq("PENDING"));
    }

    @ParameterizedTest(name = "mã số thuế \"{0}\" → hợp lệ = {1}")
    @CsvSource({"0312345678,true", "0312345678-001,true", "031234567890,true",
            "031234567,false", "03123456789,false", "0312345678-01,false", "ABC1234567,false"})
    @DisplayName("TC-PART-002: Định dạng mã số thuế: 10 số, 10 số kèm -3 số chi nhánh, hoặc 12 số")
    void taxCodeFormat(String taxCode, boolean valid) {
        PartnerApplicationRequest r = validRequest();
        r.setTaxCode(taxCode);
        if (valid) {
            assertThat(applicationService.apply(r, TRAVELLER).getTaxCode()).isEqualTo(taxCode);
        } else {
            assertThatThrownBy(() -> applicationService.apply(r, TRAVELLER))
                    .hasMessageStartingWith("Mã số thuế không đúng định dạng");
        }
    }

    @Test
    @DisplayName("TC-PART-003: Thiếu trường bắt buộc, số điện thoại sai, email liên hệ sai, mô tả 2001 ký tự → từ chối")
    void apply_invalidFields() {
        PartnerApplicationRequest r1 = validRequest();
        r1.setLegalName("  ");
        assertThatThrownBy(() -> applicationService.apply(r1, TRAVELLER)).hasMessage("Tên pháp lý không được để trống.");

        PartnerApplicationRequest r2 = validRequest();
        r2.setContactPhone("12345");
        assertThatThrownBy(() -> applicationService.apply(r2, TRAVELLER)).hasMessage("Số điện thoại không hợp lệ.");

        PartnerApplicationRequest r3 = validRequest();
        r3.setContactEmail("khong-phai-email");
        assertThatThrownBy(() -> applicationService.apply(r3, TRAVELLER)).hasMessage("Email liên hệ không hợp lệ.");

        PartnerApplicationRequest r4 = validRequest();
        r4.setDescription("a".repeat(2001));
        assertThatThrownBy(() -> applicationService.apply(r4, TRAVELLER)).hasMessage("Mô tả không được vượt quá 2000 ký tự.");

        PartnerApplicationRequest r5 = validRequest();
        r5.setDisplayName("a".repeat(256));
        assertThatThrownBy(() -> applicationService.apply(r5, TRAVELLER))
                .hasMessage("Tên đơn vị / tên hiển thị không được vượt quá 255 ký tự.");
        verify(applicationRepository, never()).save(any());
    }

    @ParameterizedTest(name = "email \"{0}\" → hợp lệ = {1}")
    @CsvSource({"lienhe@homestay.vn,true", "a.b+c@sub.domain.com.vn,true",
            "khong-phai-email,false", "a@b,false", "a@b..vn,false", "a@.vn,false", "a@b.vn.,false", "a b@c.vn,false"})
    @DisplayName("TC-PART-003 (đơn vị): Định dạng email liên hệ: tên miền gồm các nhãn không rỗng ngăn bởi dấu chấm")
    void contactEmailFormat(String email, boolean valid) {
        PartnerApplicationRequest r = validRequest();
        r.setContactEmail(email);
        if (valid) {
            assertThat(applicationService.apply(r, TRAVELLER).getContactEmail()).isEqualTo(email);
        } else {
            assertThatThrownBy(() -> applicationService.apply(r, TRAVELLER)).hasMessage("Email liên hệ không hợp lệ.");
        }
    }

    @Test
    @DisplayName("TC-PART-003 (đơn vị): Email sai dài 255 ký tự dạng dễ gây quay lui vẫn bị từ chối ngay (dưới 1 giây)")
    void contactEmailNoBacktracking() {
        PartnerApplicationRequest r = validRequest();
        r.setContactEmail("a@" + "a.".repeat(126) + " ");
        assertThat(r.getContactEmail()).hasSize(255);
        assertTimeoutPreemptively(Duration.ofSeconds(1), () ->
                assertThatThrownBy(() -> applicationService.apply(r, TRAVELLER)).hasMessage("Email liên hệ không hợp lệ."));
    }

    @Test
    @DisplayName("TC-PART-004: Không phải Traveller, đã là đối tác, hoặc đã có đơn đang chờ → không được gửi thêm đơn")
    void apply_eligibility() {
        traveller.setRole("ROLE_MODERATOR");
        assertThatThrownBy(() -> applicationService.apply(validRequest(), TRAVELLER))
                .hasMessage("Chỉ tài khoản Traveller mới được đăng ký đối tác.");

        traveller.setRole("ROLE_TRAVELLER");
        when(partnerProfileRepository.existsByUser_Id(1L)).thenReturn(true);
        assertThatThrownBy(() -> applicationService.apply(validRequest(), TRAVELLER))
                .hasMessage("Tài khoản đã có hồ sơ đối tác.");

        when(partnerProfileRepository.existsByUser_Id(1L)).thenReturn(false);
        when(applicationRepository.existsByUser_IdAndVerificationStatus(1L, "PENDING")).thenReturn(true);
        assertThatThrownBy(() -> applicationService.apply(validRequest(), TRAVELLER))
                .hasMessage("Bạn đã có đơn đăng ký đối tác đang chờ duyệt.");
        verify(applicationRepository, never()).save(any());
    }

    @Test
    @DisplayName("TC-PART-005: Mã số thuế đã được tài khoản khác đăng ký (đơn chờ hoặc đã duyệt) → từ chối")
    void apply_duplicateTaxCode() {
        when(applicationRepository.existsByTaxCodeAndVerificationStatusInAndUser_IdNot(
                eq("0312345678"), anyList(), eq(1L))).thenReturn(true);
        assertThatThrownBy(() -> applicationService.apply(validRequest(), TRAVELLER))
                .hasMessageStartingWith("Mã số thuế này đã được đăng ký bởi một tài khoản khác.");
    }

    // ---------- Admin duyệt ----------

    @Test
    @DisplayName("TC-PART-006 (đơn vị): Admin duyệt đơn → tạo hồ sơ đối tác APPROVED, cấp ROLE_PARTNER, đơn APPROVED, ghi audit")
    void approve() {
        PartnerApplication app = pendingApplication();
        var res = adminService.approve(70L, "  Hồ sơ đầy đủ ", ADMIN);

        ArgumentCaptor<PartnerProfile> profile = ArgumentCaptor.forClass(PartnerProfile.class);
        verify(partnerProfileRepository).save(profile.capture());
        assertThat(profile.getValue().getVerificationStatus()).isEqualTo("APPROVED");
        assertThat(profile.getValue().getTaxCode()).isEqualTo("0312345678");
        assertThat(profile.getValue().getVerifiedBy()).isSameAs(admin);
        assertThat(traveller.getRole()).isEqualTo("ROLE_PARTNER");
        assertThat(app.getVerificationStatus()).isEqualTo("APPROVED");
        assertThat(app.getAdminNote()).isEqualTo("Hồ sơ đầy đủ");
        assertThat(res.verificationStatus()).isEqualTo("APPROVED");
        verify(auditService).log(eq(ADMIN), isNull(), eq("APPROVE_PARTNER_APPLICATION"),
                anyString(), eq(70L), eq("PENDING"), eq("APPROVED"));
    }

    @Test
    @DisplayName("TC-PART-007: Từ chối đơn phải có lý do; đơn bị từ chối → REJECTED, người dùng vẫn là Traveller")
    void reject() {
        PartnerApplication app = pendingApplication();
        assertThatThrownBy(() -> adminService.reject(70L, "  ", ADMIN))
                .hasMessage("Vui lòng nhập lý do từ chối đơn đăng ký.");
        adminService.reject(70L, "Mã số thuế không khớp tên pháp lý", ADMIN);
        assertThat(app.getVerificationStatus()).isEqualTo("REJECTED");
        assertThat(traveller.getRole()).isEqualTo("ROLE_TRAVELLER");
        verify(partnerProfileRepository, never()).save(any());
    }

    @Test
    @DisplayName("TC-PART-008: Đơn đã xử lý không duyệt/từ chối lại được; người duyệt không phải Admin → từ chối")
    void approve_guards() {
        PartnerApplication app = pendingApplication();
        app.setVerificationStatus("REJECTED");
        assertThatThrownBy(() -> adminService.approve(70L, null, ADMIN)).hasMessage("Đơn đăng ký đã được xử lý trước đó.");

        app.setVerificationStatus("PENDING");
        assertThatThrownBy(() -> adminService.approve(70L, null, TRAVELLER))
                .hasMessage("Bạn không có quyền thực hiện thao tác này.");

        traveller.setStatus("LOCKED");
        assertThatThrownBy(() -> adminService.approve(70L, null, ADMIN))
                .hasMessage("Tài khoản người đăng ký hiện không hoạt động.");
        verify(partnerProfileRepository, never()).save(any());
    }

    @Test
    @DisplayName("TC-PART-009: Danh sách đơn: trạng thái mặc định PENDING; trạng thái lạ hoặc size 101 → từ chối")
    void listApplications_validation() {
        when(applicationRepository.findByVerificationStatus(anyString(), any()))
                .thenReturn(org.springframework.data.domain.Page.empty());
        adminService.getApplications(null, 0, 20);
        verify(applicationRepository).findByVerificationStatus(eq("PENDING"), any());
        assertThatThrownBy(() -> adminService.getApplications("DONE", 0, 20))
                .hasMessage("Trạng thái đơn đăng ký không hợp lệ.");
        assertThatThrownBy(() -> adminService.getApplications("PENDING", 0, 101))
                .hasMessage("Tham số phân trang không hợp lệ.");
    }

    // ---------- Quyền đối tác ----------

    @Test
    @DisplayName("TC-PART-010: Chỉ đối tác có hồ sơ APPROVED mới dùng được chức năng đối tác")
    void requireApprovedPartner() {
        assertThatThrownBy(() -> accessService.requireApprovedPartner(TRAVELLER))
                .hasMessage("Chỉ tài khoản đối tác mới được thực hiện thao tác này.");

        traveller.setRole("ROLE_PARTNER");
        when(partnerProfileRepository.findByUser_Id(1L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> accessService.requireApprovedPartner(TRAVELLER))
                .hasMessage("Tài khoản chưa có hồ sơ đối tác.");

        PartnerProfile profile = new PartnerProfile();
        profile.setVerificationStatus("SUSPENDED");
        when(partnerProfileRepository.findByUser_Id(1L)).thenReturn(Optional.of(profile));
        assertThatThrownBy(() -> accessService.requireApprovedPartner(TRAVELLER))
                .hasMessage("Hồ sơ đối tác chưa được quản trị viên phê duyệt.");

        profile.setVerificationStatus("approved");
        assertThat(accessService.requireApprovedPartner(TRAVELLER)).isSameAs(profile);

        traveller.setStatus("LOCKED");
        assertThatThrownBy(() -> accessService.requireApprovedPartner(TRAVELLER))
                .hasMessage("Tài khoản hiện không hoạt động.");
        verify(applicationRepository, never()).findById(anyLong());
    }
}
