package hcmute.edu.vn.backend.service;

import hcmute.edu.vn.backend.dto.ModerationDto.PageResult;
import hcmute.edu.vn.backend.dto.ModerationDto.QueueItem;
import hcmute.edu.vn.backend.dto.ModerationDto.Stats;
import hcmute.edu.vn.backend.dto.ModerationDto.TargetDetail;
import hcmute.edu.vn.backend.entity.ContentReport;
import hcmute.edu.vn.backend.entity.ModerationAction;
import hcmute.edu.vn.backend.entity.User;
import hcmute.edu.vn.backend.repository.ContentReportRepository;
import hcmute.edu.vn.backend.repository.ModerationActionRepository;
import hcmute.edu.vn.backend.repository.UserRepository;
import hcmute.edu.vn.backend.service.ModerationTargets.Target;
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
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Mô-đun MOD – kiểm thử đơn vị ModerationService (AC-MOD-03 → AC-MOD-06).
 * TC-MOD-023 (biên trang), TC-MOD-026 (trích đoạn 140), TC-MOD-030/031 (biên lý do 500),
 * TC-MOD-042 (tự kiểm duyệt), TC-MOD-044 (bảng quyết định quyền).
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ModerationServiceTest {

    @Mock ContentReportRepository reportRepository;
    @Mock ModerationActionRepository actionRepository;
    @Mock UserRepository userRepository;
    @Mock ModerationTargets targets;
    @Mock NotificationEvents notificationEvents;

    @InjectMocks ModerationService service;

    private User mod;
    private User author;

    @BeforeEach
    void setUp() {
        mod = user(100L, "ROLE_MODERATOR", "mod@example.com");
        author = user(1L, "ROLE_TRAVELLER", "a@example.com");
        when(userRepository.findByEmail("mod@example.com")).thenReturn(Optional.of(mod));
        when(reportRepository.findAllByTarget(anyString(), anyLong())).thenReturn(List.of());
        when(actionRepository.findByTarget(anyString(), anyLong())).thenReturn(List.of());
        when(reportRepository.countPendingReasons(anyString(), anyLong())).thenReturn(List.of());
    }

    private static User user(Long id, String role, String email) {
        User u = new User();
        u.setId(id);
        u.setRole(role);
        u.setEmail(email);
        u.setFullName("U" + id);
        u.setStatus("ACTIVE");
        return u;
    }

    private static Target post(Long id, User author, boolean hidden, String text) {
        return new Target("POST", id, true, hidden, author, text, null, null, null, List.of(),
                LocalDateTime.now(), hidden ? "ẩn" : null, null, null);
    }

    private void givenPost(Long id, boolean hidden) {
        when(targets.load(eq("POST"), eq(id), anyBoolean())).thenReturn(post(id, author, hidden, "Nội dung"));
    }

    // ------------------------------------------------------------------ AC-MOD-03

    @Test
    @DisplayName("TC-MOD-023: size = 0 → 20 (mặc định), page = -1 → 0; size = 100 → 50 (TC-MOD-022 đơn vị)")
    void pageBoundaries() {
        when(reportRepository.countPendingGroupsByType()).thenReturn(List.of());
        when(reportRepository.findPendingGroups(isNull(), any(Pageable.class))).thenReturn(List.of());

        PageResult<QueueItem> small = service.getQueue("mod@example.com", null, -1, 0);
        assertThat(small.size()).isEqualTo(20);
        assertThat(small.page()).isEqualTo(0);
        assertThat(service.getQueue("mod@example.com", "", null, 100).size()).isEqualTo(50);
        assertThat(service.getQueue("mod@example.com", null, 2, 50).size()).isEqualTo(50);
        assertThat(service.getQueue("mod@example.com", null, 2, 1).size()).isEqualTo(1);
    }

    @Test
    @DisplayName("TC-MOD-026: Trích đoạn bài 200 ký tự = 140 ký tự đầu + “…”; đếm báo cáo và lý do đúng")
    void queue_excerptAndCounts() {
        String text = "a".repeat(200);
        List<Object[]> groups = new ArrayList<>();
        groups.add(new Object[]{"POST", 10L, 2L, LocalDateTime.now()});
        List<Object[]> counts = new ArrayList<>();
        counts.add(new Object[]{"POST", 1L});
        counts.add(new Object[]{"POST_COMMENT", 3L});
        List<Object[]> reasons = new ArrayList<>();
        reasons.add(new Object[]{"SPAM", 1L});
        reasons.add(new Object[]{null, 1L});
        when(reportRepository.countPendingGroupsByType()).thenReturn(counts);
        when(reportRepository.findPendingGroups(eq("POST"), any(Pageable.class))).thenReturn(groups);
        when(reportRepository.countPendingReasons("POST", 10L)).thenReturn(reasons);
        when(targets.load("POST", 10L, false)).thenReturn(post(10L, author, false, text));

        PageResult<QueueItem> page = service.getQueue("mod@example.com", "post", 0, 20);

        assertThat(page.total()).isEqualTo(1);
        QueueItem item = page.items().get(0);
        assertThat(item.excerpt()).hasSize(141).endsWith("…").startsWith("a".repeat(140));
        assertThat(item.reportCount()).isEqualTo(2);
        assertThat(item.reasons()).containsEntry("SPAM", 1L).containsEntry("OTHER", 1L);
        assertThat(item.author().id()).isEqualTo(1L);
        assertThat(item.unavailable()).isFalse();
    }

    @Test
    @DisplayName("Trích đoạn: đúng 140 ký tự giữ nguyên; chỉ có ảnh; nội dung đã xóa")
    void excerpt_edgeCases() {
        List<Object[]> groups = new ArrayList<>();
        groups.add(new Object[]{"POST", 10L, 1L, LocalDateTime.now()});
        groups.add(new Object[]{"POST", 11L, 1L, LocalDateTime.now()});
        groups.add(new Object[]{"POST", 12L, 1L, LocalDateTime.now()});
        when(reportRepository.countPendingGroupsByType()).thenReturn(List.of());
        when(reportRepository.findPendingGroups(isNull(), any(Pageable.class))).thenReturn(groups);
        when(targets.load("POST", 10L, false)).thenReturn(post(10L, author, false, "b".repeat(140)));
        when(targets.load("POST", 11L, false)).thenReturn(new Target("POST", 11L, true, false, author, "  ",
                null, null, null, List.of(new hcmute.edu.vn.backend.dto.ModerationDto.MediaItem("u", "IMAGE")),
                null, null, null, null));
        when(targets.load("POST", 12L, false)).thenReturn(Target.missing("POST", 12L));

        List<QueueItem> items = service.getQueue("mod@example.com", null, 0, 20).items();

        assertThat(items.get(0).excerpt()).hasSize(140);
        assertThat(items.get(1).excerpt()).isEqualTo("(Chỉ có ảnh / video)");
        assertThat(items.get(2).excerpt()).isNull();
        assertThat(items.get(2).unavailable()).isTrue();
        assertThat(items.get(2).author()).isNull();
    }

    @Test
    @DisplayName("TC-MOD-024 (đơn vị): Thống kê đủ 3 loại nội dung")
    void stats() {
        List<Object[]> counts = new ArrayList<>();
        counts.add(new Object[]{"POST", 2L});
        when(reportRepository.countPendingGroupsByType()).thenReturn(counts);
        when(reportRepository.countByStatus(ContentReport.PENDING)).thenReturn(5L);
        when(actionRepository.countByCreatedAtAfter(any())).thenReturn(1L);

        Stats stats = service.getStats("mod@example.com");

        assertThat(stats.pendingContents()).isEqualTo(2);
        assertThat(stats.pendingReports()).isEqualTo(5);
        assertThat(stats.pendingByType()).containsKeys("POST", "POST_COMMENT", "PLACE_REVIEW");
        assertThat(stats.actionsToday()).isEqualTo(1);
    }

    @Test
    @DisplayName("TC-MOD-019/025 (đơn vị): Người dùng thường bị từ chối; loại lọc sai bị từ chối; tài khoản khóa bị từ chối")
    void staffAndTypeChecks() {
        when(userRepository.findByEmail("a@example.com")).thenReturn(Optional.of(author));
        assertThatThrownBy(() -> service.getQueue("a@example.com", null, 0, 20)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.getQueue("mod@example.com", "ABC", 0, 20)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.getStats("ghost@example.com")).isInstanceOf(AccessDeniedException.class);
        mod.setStatus("LOCKED");
        assertThatThrownBy(() -> service.getStats("mod@example.com"))
                .hasMessage("Tài khoản hiện không hoạt động.");
    }

    // ------------------------------------------------------------------ AC-MOD-04

    @Test
    @DisplayName("TC-MOD-030: Lý do ẩn đúng 500 ký tự được chấp nhận; báo cáo đóng RESOLVED/HIDDEN; ghi HIDE")
    void hide_reason500_isAccepted() {
        givenPost(10L, false);
        when(reportRepository.closePending(eq("POST"), eq(10L), eq(ContentReport.RESOLVED), eq("HIDDEN"), eq(mod), any()))
                .thenReturn(2);

        TargetDetail detail = service.hide("mod@example.com", "post", 10L, "r".repeat(500));

        assertThat(detail.targetId()).isEqualTo(10L);
        verify(targets).hide(any(Target.class), eq(mod), eq("r".repeat(500)));
        ArgumentCaptor<ModerationAction> action = ArgumentCaptor.forClass(ModerationAction.class);
        verify(actionRepository).save(action.capture());
        assertThat(action.getValue().getAction()).isEqualTo(ModerationAction.HIDE);
        assertThat(action.getValue().getReportCount()).isEqualTo(2);
        assertThat(action.getValue().getTargetAuthorId()).isEqualTo(1L);
        verify(notificationEvents).onContentModerated(true, "POST", 10L, 1L, 10L, "r".repeat(500));
        verify(notificationEvents).onReportsReviewed(anyList(), eq("POST"), eq(10L), eq(100L));
    }

    @Test
    @DisplayName("TC-MOD-031: Lý do ẩn 501 ký tự bị từ chối, không ẩn")
    void hide_reason501_isRejected() {
        givenPost(10L, false);
        assertThatThrownBy(() -> service.hide("mod@example.com", "POST", 10L, "r".repeat(501)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Lý do tối đa 500 ký tự.");
        verify(targets, never()).hide(any(), any(), any());
    }

    @Test
    @DisplayName("TC-MOD-029/032 (đơn vị): Ẩn không lý do; ẩn bài đã ẩn; ẩn nội dung đã xóa")
    void hide_rejections() {
        givenPost(10L, false);
        assertThatThrownBy(() -> service.hide("mod@example.com", "POST", 10L, "  "))
                .hasMessage("Vui lòng nhập lý do ẩn nội dung.");
        givenPost(11L, true);
        assertThatThrownBy(() -> service.hide("mod@example.com", "POST", 11L, "Spam"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Nội dung này đã bị ẩn từ trước.");
        when(targets.load("POST", 12L, true)).thenReturn(Target.missing("POST", 12L));
        assertThatThrownBy(() -> service.hide("mod@example.com", "POST", 12L, "Spam"))
                .isInstanceOf(IllegalStateException.class);
        verify(targets, never()).hide(any(), any(), any());
    }

    @Test
    @DisplayName("TC-MOD-042: Kiểm duyệt viên ẩn nội dung của chính mình bị từ chối")
    void hide_ownContent_isDenied() {
        when(targets.load(eq("POST"), eq(10L), anyBoolean())).thenReturn(post(10L, mod, false, "x"));
        assertThatThrownBy(() -> service.hide("mod@example.com", "POST", 10L, "Spam"))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Bạn không thể kiểm duyệt nội dung của chính mình.");
        verify(targets, never()).hide(any(), any(), any());
    }

    // ------------------------------------------------------------------ AC-MOD-05

    @Test
    @DisplayName("TC-MOD-036/037 (đơn vị): Khôi phục bài đã ẩn; khôi phục bài không ẩn bị 409")
    void restore() {
        givenPost(10L, true);
        service.restore("mod@example.com", "POST", 10L, null);
        verify(targets).restore(any(Target.class), eq(mod), isNull());
        verify(notificationEvents).onContentModerated(false, "POST", 10L, 1L, 10L, null);

        givenPost(11L, false);
        assertThatThrownBy(() -> service.restore("mod@example.com", "POST", 11L, null))
                .hasMessage("Nội dung này không bị ẩn.");
    }

    @Test
    @DisplayName("TC-MOD-038/039 (đơn vị): Bỏ qua đóng báo cáo REJECTED; không còn báo cáo chờ bị 409; nội dung đã xóa vẫn bỏ qua được")
    void dismiss() {
        Target comment = new Target("POST_COMMENT", 20L, true, false, author, "c", null, null, 10L, List.of(),
                null, null, null, null);
        when(targets.load(eq("POST_COMMENT"), eq(20L), anyBoolean())).thenReturn(comment);
        when(reportRepository.closePending(eq("POST_COMMENT"), eq(20L), eq(ContentReport.REJECTED), eq("DISMISSED"), eq(mod), any()))
                .thenReturn(1).thenReturn(0);

        service.dismiss("mod@example.com", "post_comment", 20L, "Không vi phạm");
        verify(targets, never()).hide(any(), any(), any());
        assertThatThrownBy(() -> service.dismiss("mod@example.com", "POST_COMMENT", 20L, null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageStartingWith("Không còn báo cáo nào đang chờ xử lý");

        when(targets.load(eq("POST"), eq(12L), anyBoolean())).thenReturn(Target.missing("POST", 12L));
        when(reportRepository.closePending(eq("POST"), eq(12L), any(), any(), any(), any())).thenReturn(1);
        TargetDetail gone = service.dismiss("mod@example.com", "POST", 12L, null);
        assertThat(gone.unavailable()).isTrue();
        assertThat(gone.canModerate()).isFalse();
    }

    // ------------------------------------------------------------------ AC-MOD-06

    @Test
    @DisplayName("TC-MOD-043 (đơn vị): Mở chi tiết nội dung chưa bị báo cáo/xử lý → 404")
    void detail_requiresReportOrAction() {
        givenPost(10L, false);
        assertThatThrownBy(() -> service.getDetail("mod@example.com", "POST", 10L))
                .isInstanceOf(NoSuchElementException.class)
                .hasMessage("Không tìm thấy nội dung.");

        ContentReport report = new ContentReport();
        report.setId(1L);
        report.setReporter(user(2L, "ROLE_TRAVELLER", "b@example.com"));
        report.setReasonCode("SPAM");
        when(reportRepository.findAllByTarget("POST", 10L)).thenReturn(List.of(report));
        TargetDetail detail = service.getDetail("mod@example.com", "POST", 10L);
        assertThat(detail.reports()).hasSize(1);
        assertThat(detail.canModerate()).isTrue();
    }

    @Test
    @DisplayName("TC-MOD-033 (đơn vị): Lịch sử kiểm duyệt kèm tên tác giả nội dung")
    void actions() {
        ModerationAction a = new ModerationAction();
        a.setId(1L);
        a.setActor(mod);
        a.setAction(ModerationAction.HIDE);
        a.setTargetType("POST");
        a.setTargetId(10L);
        a.setTargetAuthorId(1L);
        a.setReportCount(2);
        when(actionRepository.findRecent(any(Pageable.class))).thenReturn(List.of(a));
        when(actionRepository.count()).thenReturn(1L);
        when(userRepository.findAllById(any())).thenReturn(List.of(author));

        var page = service.getActions("mod@example.com", null, null);

        assertThat(page.total()).isEqualTo(1);
        assertThat(page.items().get(0).action()).isEqualTo("HIDE");
        assertThat(page.items().get(0).reportCount()).isEqualTo(2);
        assertThat(page.items().get(0).targetAuthorName()).isEqualTo("U1");
    }

    /** TC-MOD-044: bảng quyết định actor × tác giả (null = được phép). */
    @ParameterizedTest(name = "TC-MOD-044 [{index}] actor={0}, author={1} → allowed={2}")
    @CsvSource({
            "ROLE_MODERATOR, ROLE_TRAVELLER, true",
            "ROLE_MODERATOR, ROLE_MODERATOR, false",
            "ROLE_MODERATOR, ROLE_ADMIN,     false",
            "ROLE_MODERATOR, SELF,           false",
            "ROLE_MODERATOR, NONE,           true",
            "ROLE_ADMIN,     ROLE_TRAVELLER, true",
            "ROLE_ADMIN,     ROLE_MODERATOR, true",
            "ROLE_ADMIN,     ROLE_ADMIN,     true",
            "ROLE_ADMIN,     SELF,           false",
            "ROLE_ADMIN,     NONE,           true"
    })
    void denyReason_decisionTable(String actorRole, String authorRole, boolean allowed) {
        User actor = user(100L, actorRole, "x@example.com");
        User target = switch (authorRole) {
            case "SELF" -> actor;
            case "NONE" -> null;
            default -> user(200L, authorRole, "y@example.com");
        };
        String reason = ModerationService.denyReason(actor, target);
        if (allowed) {
            assertThat(reason).isNull();
        } else {
            assertThat(reason).isNotBlank();
        }
    }

    @Test
    @DisplayName("isStaff chỉ đúng với MODERATOR/ADMIN")
    void isStaff() {
        assertThat(ModerationService.isStaff(null)).isFalse();
        assertThat(ModerationService.isStaff(author)).isFalse();
        assertThat(ModerationService.isStaff(mod)).isTrue();
    }
}
