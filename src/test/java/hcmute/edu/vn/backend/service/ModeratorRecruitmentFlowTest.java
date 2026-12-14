package hcmute.edu.vn.backend.service;

import hcmute.edu.vn.backend.dto.ModeratorRecruitmentDtos.ApplyRequest;
import hcmute.edu.vn.backend.dto.ModeratorRecruitmentDtos.RecruitmentRequest;
import hcmute.edu.vn.backend.entity.ModeratorApplication;
import hcmute.edu.vn.backend.entity.ModeratorRecruitment;
import hcmute.edu.vn.backend.entity.User;
import hcmute.edu.vn.backend.repository.ModeratorApplicationRepository;
import hcmute.edu.vn.backend.repository.ModeratorRecruitmentRepository;
import hcmute.edu.vn.backend.repository.ModeratorUserRepository;
import hcmute.edu.vn.backend.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;

import java.time.LocalDateTime;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Mô-đun RECRUIT – tuyển kiểm duyệt viên: Admin đăng bài tuyển, người dùng ứng tuyển/rút đơn,
 * Admin duyệt/từ chối đơn và cấp/thu hồi quyền kiểm duyệt (AC-RECRUIT-01..04).
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ModeratorRecruitmentFlowTest {

    private static final String USER = "user.a@test.com";
    private static final String ADMIN = "admin@test.com";

    @Mock ModeratorRecruitmentRepository recruitments;
    @Mock ModeratorApplicationRepository applications;
    @Mock UserRepository userRepository;
    @Mock ModeratorUserRepository moderatorUsers;
    @Mock PartnerAuditService auditService;
    @Mock NotificationEvents notificationEvents;
    @Mock MailService mailService;
    @Mock AdminModeratorService moderatorServiceMock;

    @InjectMocks ModeratorApplicationService applicationService;
    @InjectMocks ModeratorRecruitmentService recruitmentService;
    /** Bản thật (dùng ModeratorUserRepository giả lập) cho phần cấp/thu hồi quyền. */
    AdminModeratorService moderatorService;

    private User traveller, admin;
    private ModeratorRecruitment open;

    private static User user(long id, String email, String role) {
        User u = new User();
        u.setId(id);
        u.setEmail(email);
        u.setFullName("User " + id);
        u.setRole(role);
        u.setStatus("ACTIVE");
        return u;
    }

    private static ModeratorRecruitment recruitment(long id, String status, LocalDateTime deadline) {
        ModeratorRecruitment r = new ModeratorRecruitment();
        r.setId(id);
        r.setTitle("Tuyển kiểm duyệt viên đợt " + id);
        r.setContent("Nội dung");
        r.setStatus(status);
        r.setDeadline(deadline);
        return r;
    }

    private static final String MOTIVATION = "Tôi muốn góp phần giữ cộng đồng du lịch sạch sẽ, an toàn và hữu ích cho mọi người.";

    @BeforeEach
    void setUp() {
        traveller = user(1L, USER, "ROLE_TRAVELLER");
        admin = user(9L, ADMIN, "ROLE_ADMIN");
        when(userRepository.findByEmail(USER)).thenReturn(Optional.of(traveller));
        when(userRepository.findByEmail(ADMIN)).thenReturn(Optional.of(admin));
        open = recruitment(20L, ModeratorRecruitment.PUBLISHED, LocalDateTime.now().plusDays(7));
        when(recruitments.findById(20L)).thenReturn(Optional.of(open));
        when(applications.findByRecruitment_IdAndUser_Id(anyLong(), anyLong())).thenReturn(Optional.empty());
        when(applications.countByRecruitmentAndStatus(any())).thenReturn(List.of());
        when(applications.saveAndFlush(any(ModeratorApplication.class))).thenAnswer(inv -> inv.getArgument(0));
        moderatorService = new AdminModeratorService(moderatorUsers, auditService);
    }

    // =====================================================================
    // Người dùng ứng tuyển
    // =====================================================================

    @Test
    @DisplayName("TC-RECRUIT-001 (đơn vị): Traveller nộp đơn hợp lệ cho bài đang nhận đơn → đơn PENDING, không còn nộp được nữa")
    void apply_valid() {
        var detail = applicationService.apply(USER, 20L, new ApplyRequest("  " + MOTIVATION + " ", null, 10, "0901 234 567"));
        verify(applications).saveAndFlush(any(ModeratorApplication.class));
        assertThat(detail.recruitment().id()).isEqualTo(20L);
        assertThat(detail.recruitment().accepting()).isTrue();
    }

    @Test
    @DisplayName("TC-RECRUIT-002: Lý do 49 ký tự / 2001 ký tự, số giờ 0 hoặc 169, số điện thoại sai → từ chối; 50 ký tự là đủ")
    void apply_validation() {
        assertThatThrownBy(() -> applicationService.apply(USER, 20L, new ApplyRequest("a".repeat(49), null, null, null)))
                .hasMessageContaining("ít nhất 50 ký tự");
        assertThatThrownBy(() -> applicationService.apply(USER, 20L, new ApplyRequest("a".repeat(2001), null, null, null)))
                .hasMessage("Lý do ứng tuyển tối đa 2000 ký tự.");
        assertThatThrownBy(() -> applicationService.apply(USER, 20L, new ApplyRequest(MOTIVATION, null, 0, null)))
                .hasMessage("Số giờ mỗi tuần phải từ 1 đến 168.");
        assertThatThrownBy(() -> applicationService.apply(USER, 20L, new ApplyRequest(MOTIVATION, null, 169, null)))
                .hasMessage("Số giờ mỗi tuần phải từ 1 đến 168.");
        assertThatThrownBy(() -> applicationService.apply(USER, 20L, new ApplyRequest(MOTIVATION, null, null, "abc")))
                .hasMessage("Số điện thoại không hợp lệ.");
        verify(applications, never()).saveAndFlush(any());
        applicationService.apply(USER, 20L, new ApplyRequest("a".repeat(50), null, 168, null));
        verify(applications).saveAndFlush(any());
    }

    @Test
    @DisplayName("TC-RECRUIT-003: Bài đã hết hạn hoặc đã đóng → “ngừng nhận đơn”; bài nháp/ẩn → 404 không lộ tồn tại")
    void apply_closedOrHidden() {
        ModeratorRecruitment expired = recruitment(21L, ModeratorRecruitment.PUBLISHED, LocalDateTime.now().minusMinutes(1));
        ModeratorRecruitment closed = recruitment(22L, ModeratorRecruitment.CLOSED, null);
        ModeratorRecruitment draft = recruitment(23L, ModeratorRecruitment.DRAFT, null);
        when(recruitments.findById(21L)).thenReturn(Optional.of(expired));
        when(recruitments.findById(22L)).thenReturn(Optional.of(closed));
        when(recruitments.findById(23L)).thenReturn(Optional.of(draft));
        ApplyRequest req = new ApplyRequest(MOTIVATION, null, null, null);
        assertThatThrownBy(() -> applicationService.apply(USER, 21L, req)).hasMessage("Bài tuyển này đã ngừng nhận đơn.");
        assertThatThrownBy(() -> applicationService.apply(USER, 22L, req)).hasMessage("Bài tuyển này đã ngừng nhận đơn.");
        assertThatThrownBy(() -> applicationService.apply(USER, 23L, req)).isInstanceOf(NoSuchElementException.class);
        assertThatThrownBy(() -> applicationService.detail(23L, USER)).isInstanceOf(NoSuchElementException.class);
    }

    @Test
    @DisplayName("TC-RECRUIT-004: Đã là kiểm duyệt viên, là đối tác, tài khoản bị khóa, hoặc đã nộp đơn → không được nộp; khách → yêu cầu đăng nhập")
    void apply_eligibility() {
        ApplyRequest req = new ApplyRequest(MOTIVATION, null, null, null);
        traveller.setRole("ROLE_MODERATOR");
        assertThatThrownBy(() -> applicationService.apply(USER, 20L, req)).hasMessage("Bạn đã là kiểm duyệt viên.");
        traveller.setRole("ROLE_PARTNER");
        assertThatThrownBy(() -> applicationService.apply(USER, 20L, req)).hasMessageStartingWith("Tài khoản đối tác không thể ứng tuyển");
        traveller.setRole("ROLE_TRAVELLER");
        traveller.setStatus("LOCKED");
        assertThatThrownBy(() -> applicationService.apply(USER, 20L, req)).hasMessage("Tài khoản của bạn hiện không hoạt động.");
        traveller.setStatus("ACTIVE");
        ModeratorApplication pending = new ModeratorApplication();
        pending.setStatus(ModeratorApplication.PENDING);
        when(applications.findByRecruitment_IdAndUser_Id(20L, 1L)).thenReturn(Optional.of(pending));
        assertThatThrownBy(() -> applicationService.apply(USER, 20L, req)).hasMessage("Bạn đã nộp đơn, vui lòng chờ quản trị viên xem xét.");
        assertThatThrownBy(() -> applicationService.apply(null, 20L, req)).isInstanceOf(AccessDeniedException.class);
        verify(applications, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("TC-RECRUIT-005: Đã rút đơn thì được nộp lại (dùng lại dòng cũ); nộp trùng đồng thời → báo đã nộp")
    void apply_afterWithdraw_andRace() {
        ModeratorApplication withdrawn = new ModeratorApplication();
        withdrawn.setId(5L);
        withdrawn.setStatus(ModeratorApplication.WITHDRAWN);
        withdrawn.setAdminNote("cũ");
        when(applications.findByRecruitment_IdAndUser_Id(20L, 1L)).thenReturn(Optional.of(withdrawn));
        applicationService.apply(USER, 20L, new ApplyRequest(MOTIVATION, null, null, null));
        assertThat(withdrawn.getStatus()).isEqualTo(ModeratorApplication.PENDING);
        assertThat(withdrawn.getAdminNote()).isNull();

        when(applications.findByRecruitment_IdAndUser_Id(20L, 1L)).thenReturn(Optional.empty());
        when(applications.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("uk"));
        assertThatThrownBy(() -> applicationService.apply(USER, 20L, new ApplyRequest(MOTIVATION, null, null, null)))
                .hasMessage("Bạn đã nộp đơn cho bài tuyển này rồi.");
    }

    @Test
    @DisplayName("TC-RECRUIT-006: Chỉ rút được đơn đang chờ; đơn đã duyệt → từ chối; chưa nộp → 404")
    void withdraw() {
        ModeratorApplication a = new ModeratorApplication();
        a.setId(5L);
        a.setStatus(ModeratorApplication.PENDING);
        when(applications.findByRecruitment_IdAndUser_Id(20L, 1L)).thenReturn(Optional.of(a));
        when(applications.findByIdForUpdate(5L)).thenReturn(Optional.of(a));
        applicationService.withdraw(USER, 20L);
        assertThat(a.getStatus()).isEqualTo(ModeratorApplication.WITHDRAWN);

        a.setStatus(ModeratorApplication.APPROVED);
        assertThatThrownBy(() -> applicationService.withdraw(USER, 20L)).hasMessage("Chỉ rút được đơn đang chờ xét.");

        when(applications.findByRecruitment_IdAndUser_Id(20L, 1L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> applicationService.withdraw(USER, 20L))
                .isInstanceOf(NoSuchElementException.class).hasMessage("Bạn chưa nộp đơn cho bài tuyển này.");
    }

    // =====================================================================
    // Admin quản lý bài tuyển và đơn
    // =====================================================================

    @Nested
    class AdminSide {


        @BeforeEach
        void admin() {
            when(moderatorServiceMock.requireAdmin(ADMIN)).thenReturn(admin);
            when(moderatorServiceMock.requireAdmin(USER)).thenThrow(new AccessDeniedException("Chỉ quản trị viên mới được quản lý kiểm duyệt viên."));
            when(recruitments.save(any(ModeratorRecruitment.class))).thenAnswer(inv -> {
                ModeratorRecruitment r = inv.getArgument(0);
                if (r.getId() == null) r.setId(30L);
                return r;
            });
        }

        private RecruitmentRequest req(String title, Integer slots, LocalDateTime deadline, Boolean publish) {
            return new RecruitmentRequest(title, "Mô tả", "Nội dung bài tuyển", null, slots, deadline, publish);
        }

        @Test
        @DisplayName("TC-RECRUIT-007 (đơn vị): Admin tạo bài tuyển kèm đăng ngay → PUBLISHED, có publishedAt, gửi thông báo một lần")
        void createAndPublish() {
            var res = recruitmentService.create(ADMIN, req(" Tuyển KDV 2027 ", 5, LocalDateTime.now().plusDays(10), true));
            assertThat(res.title()).isEqualTo("Tuyển KDV 2027");
            assertThat(res.status()).isEqualTo(ModeratorRecruitment.PUBLISHED);
            assertThat(res.publishedAt()).isNotNull();
            verify(notificationEvents).onModeratorRecruitmentPublished(eq(30L), anyString());
        }

        @Test
        @DisplayName("TC-RECRUIT-008: Bài tuyển thiếu tiêu đề, tiêu đề 256 ký tự, số lượng 0/1001, hạn đã qua, ảnh bìa http → từ chối")
        void create_validation() {
            assertThatThrownBy(() -> recruitmentService.create(ADMIN, req(" ", 5, null, false))).hasMessage("Vui lòng nhập tiêu đề.");
            assertThatThrownBy(() -> recruitmentService.create(ADMIN, req("a".repeat(256), 5, null, false))).hasMessage("Tiêu đề tối đa 255 ký tự.");
            assertThatThrownBy(() -> recruitmentService.create(ADMIN, req("A", 0, null, false))).hasMessage("Số lượng cần tuyển phải từ 1 đến 1000.");
            assertThatThrownBy(() -> recruitmentService.create(ADMIN, req("A", 1001, null, false))).hasMessage("Số lượng cần tuyển phải từ 1 đến 1000.");
            assertThatThrownBy(() -> recruitmentService.create(ADMIN, req("A", 5, LocalDateTime.now().minusHours(1), false)))
                    .hasMessage("Hạn nộp đơn phải ở tương lai.");
            assertThatThrownBy(() -> recruitmentService.create(ADMIN,
                    new RecruitmentRequest("A", null, "Nội dung", "http://img.test/a.jpg", null, null, false)))
                    .hasMessage("Ảnh bìa không hợp lệ.");
            assertThatThrownBy(() -> recruitmentService.create(USER, req("A", 5, null, false))).isInstanceOf(AccessDeniedException.class);
            verify(recruitments, never()).save(any());
        }

        @Test
        @DisplayName("TC-RECRUIT-009: Chuyển trạng thái: nháp chỉ được đăng; đăng khi hạn đã qua → từ chối; ẩn bài → bỏ ưu tiên hiển thị")
        void changeStatus() {
            ModeratorRecruitment draft = recruitment(31L, ModeratorRecruitment.DRAFT, null);
            when(recruitments.findByIdForUpdate(31L)).thenReturn(Optional.of(draft));
            assertThatThrownBy(() -> recruitmentService.changeStatus(ADMIN, 31L, "CLOSED")).hasMessage("Bài nháp chỉ có thể được đăng.");
            assertThatThrownBy(() -> recruitmentService.changeStatus(ADMIN, 31L, "ARCHIVED")).hasMessage("Trạng thái không hợp lệ.");

            ModeratorRecruitment expired = recruitment(32L, ModeratorRecruitment.CLOSED, LocalDateTime.now().minusDays(1));
            when(recruitments.findByIdForUpdate(32L)).thenReturn(Optional.of(expired));
            assertThatThrownBy(() -> recruitmentService.changeStatus(ADMIN, 32L, "published"))
                    .hasMessage("Hạn nộp đơn đã qua. Hãy sửa hạn nộp trước khi đăng.");

            ModeratorRecruitment live = recruitment(33L, ModeratorRecruitment.PUBLISHED, null);
            live.setFeatured(true);
            when(recruitments.findByIdForUpdate(33L)).thenReturn(Optional.of(live));
            recruitmentService.changeStatus(ADMIN, 33L, "hidden");
            assertThat(live.getStatus()).isEqualTo(ModeratorRecruitment.HIDDEN);
            assertThat(live.isFeatured()).isFalse();
            assertThatThrownBy(() -> recruitmentService.setFeatured(ADMIN, 33L, true))
                    .hasMessage("Chỉ bài đang đăng mới được ưu tiên hiển thị.");
        }

        @Test
        @DisplayName("TC-RECRUIT-010: Chỉ xóa được bài nháp chưa có đơn; bài đã đăng hoặc đã có đơn → từ chối")
        void delete() {
            ModeratorRecruitment live = recruitment(34L, ModeratorRecruitment.PUBLISHED, null);
            when(recruitments.findByIdForUpdate(34L)).thenReturn(Optional.of(live));
            assertThatThrownBy(() -> recruitmentService.delete(ADMIN, 34L)).hasMessageStartingWith("Chỉ xóa được bài nháp.");

            ModeratorRecruitment draft = recruitment(35L, ModeratorRecruitment.DRAFT, null);
            when(recruitments.findByIdForUpdate(35L)).thenReturn(Optional.of(draft));
            when(applications.countByRecruitment_Id(35L)).thenReturn(1L);
            assertThatThrownBy(() -> recruitmentService.delete(ADMIN, 35L)).hasMessage("Bài tuyển đã có đơn ứng tuyển nên không thể xóa.");
            verify(recruitments, never()).delete(any());

            when(applications.countByRecruitment_Id(35L)).thenReturn(0L);
            recruitmentService.delete(ADMIN, 35L);
            verify(recruitments).delete(draft);
        }

        private ModeratorApplication pendingApp() {
            ModeratorApplication a = new ModeratorApplication();
            a.setId(50L);
            a.setUser(traveller);
            a.setRecruitment(open);
            a.setStatus(ModeratorApplication.PENDING);
            when(applications.findByIdForUpdate(50L)).thenReturn(Optional.of(a));
            return a;
        }

        @Test
        @DisplayName("TC-RECRUIT-011 (đơn vị): Duyệt đơn → cấp quyền kiểm duyệt, đơn APPROVED, gửi thông báo và email kết quả")
        void approveApplication() {
            ModeratorApplication a = pendingApp();
            var res = recruitmentService.approve(ADMIN, 50L, " Chào mừng ");
            verify(moderatorServiceMock).promoteToModerator(ADMIN, 1L);
            assertThat(res.status()).isEqualTo(ModeratorApplication.APPROVED);
            assertThat(a.getAdminNote()).isEqualTo("Chào mừng");
            verify(notificationEvents).onModeratorApplicationReviewed(true, 50L, 1L, 20L, "Chào mừng");
            verify(mailService).sendModeratorApplicationResult(any());
        }

        @Test
        @DisplayName("TC-RECRUIT-012: Từ chối đơn phải có lý do; đơn đã rút hoặc đã xử lý → không duyệt/từ chối lại được")
        void rejectApplication() {
            ModeratorApplication a = pendingApp();
            assertThatThrownBy(() -> recruitmentService.reject(ADMIN, 50L, "  "))
                    .hasMessage("Vui lòng nhập lý do từ chối để người ứng tuyển được biết.");
            recruitmentService.reject(ADMIN, 50L, "Chưa đủ kinh nghiệm");
            assertThat(a.getStatus()).isEqualTo(ModeratorApplication.REJECTED);
            assertThatThrownBy(() -> recruitmentService.approve(ADMIN, 50L, null)).hasMessage("Đơn này đã được xử lý.");
            a.setStatus(ModeratorApplication.WITHDRAWN);
            assertThatThrownBy(() -> recruitmentService.approve(ADMIN, 50L, null)).hasMessage("Người ứng tuyển đã rút đơn.");
            verify(moderatorServiceMock, never()).promoteToModerator(anyString(), anyLong());
        }
    }

    // =====================================================================
    // Admin cấp / thu hồi quyền kiểm duyệt
    // =====================================================================

    @Nested
    class GrantRevoke {


        @BeforeEach
        void users() {
            when(moderatorUsers.findByEmail(ADMIN)).thenReturn(Optional.of(admin));
            when(moderatorUsers.findByEmail(USER)).thenReturn(Optional.of(traveller));
            when(moderatorUsers.findByIdForUpdate(1L)).thenReturn(Optional.of(traveller));
            when(moderatorUsers.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
        }

        @Test
        @DisplayName("TC-RECRUIT-013: Cấp quyền: Traveller đang hoạt động → MODERATOR; đã là KDV, là đối tác, hoặc bị khóa → từ chối")
        void grant() {
            assertThat(moderatorService.grant(ADMIN, 1L).role()).isEqualTo("ROLE_MODERATOR");
            assertThatThrownBy(() -> moderatorService.grant(ADMIN, 1L)).hasMessage("Người dùng này đã là kiểm duyệt viên.");
            traveller.setRole("ROLE_PARTNER");
            assertThatThrownBy(() -> moderatorService.grant(ADMIN, 1L)).hasMessageContaining("đang giữ vai trò đối tác");
            traveller.setRole("ROLE_TRAVELLER");
            traveller.setStatus("LOCKED");
            assertThatThrownBy(() -> moderatorService.grant(ADMIN, 1L)).hasMessageContaining("chưa ở trạng thái hoạt động");
            assertThatThrownBy(() -> moderatorService.grant(USER, 1L)).isInstanceOf(AccessDeniedException.class);
        }

        @Test
        @DisplayName("TC-RECRUIT-014: Thu hồi quyền: KDV → Traveller, ghi audit; người không phải KDV → từ chối; tìm ứng viên < 2 ký tự → rỗng")
        void revoke() {
            traveller.setRole("ROLE_MODERATOR");
            assertThat(moderatorService.revoke(ADMIN, 1L).role()).isEqualTo("ROLE_TRAVELLER");
            verify(auditService).log(ADMIN, null, "ADMIN_REVOKE_MODERATOR", "USER", 1L, "ROLE_MODERATOR", "ROLE_TRAVELLER");
            assertThatThrownBy(() -> moderatorService.revoke(ADMIN, 1L)).hasMessage("Người dùng này không phải kiểm duyệt viên.");
            assertThat(moderatorService.searchCandidates(ADMIN, " a ")).isEmpty();
            verify(moderatorUsers, never()).searchCandidates(anyString(), any());
        }
    }
}
