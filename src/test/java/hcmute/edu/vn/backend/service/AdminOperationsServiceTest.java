package hcmute.edu.vn.backend.service;

import hcmute.edu.vn.backend.entity.Alert;
import hcmute.edu.vn.backend.entity.Post;
import hcmute.edu.vn.backend.entity.Report;
import hcmute.edu.vn.backend.entity.User;
import hcmute.edu.vn.backend.repository.AlertRepository;
import hcmute.edu.vn.backend.repository.ModeratorApplicationRepository;
import hcmute.edu.vn.backend.repository.PartnerApplicationRepository;
import hcmute.edu.vn.backend.repository.PartnerBusinessRepository;
import hcmute.edu.vn.backend.repository.PartnerProfileRepository;
import hcmute.edu.vn.backend.repository.PartnerSubmissionRepository;
import hcmute.edu.vn.backend.repository.PostRepository;
import hcmute.edu.vn.backend.repository.ReportRepository;
import hcmute.edu.vn.backend.repository.UserRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Mô-đun ADMIN – Admin xử lý báo cáo/cảnh báo (AdminService) và bảng điều khiển tổng quan
 * (AdminDashboardService, truy vấn native được giả lập qua EntityManager) – AC-ADMIN-02, AC-ADMIN-03.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AdminOperationsServiceTest {

    private static final String ADMIN = "admin@test.com";
    private static final String MOD = "mod@test.com";

    @Mock AlertRepository alertRepository;
    @Mock ReportRepository reportRepository;
    @Mock PostRepository postRepository;
    @Mock UserRepository userRepository;
    @Mock PartnerAuditService auditService;
    @Mock PartnerProfileRepository partnerProfileRepository;
    @Mock PartnerApplicationRepository applicationRepository;
    @Mock PartnerBusinessRepository businessRepository;
    @Mock PartnerSubmissionRepository submissionRepository;
    @Mock ModeratorApplicationRepository moderatorApplicationRepository;
    @Mock EntityManager entityManager;

    @InjectMocks AdminService adminService;
    @InjectMocks AdminDashboardService dashboardService;

    private User admin;

    @BeforeEach
    void setUp() {
        admin = new User();
        admin.setId(9L);
        admin.setEmail(ADMIN);
        admin.setRole("ROLE_ADMIN");
        admin.setStatus("ACTIVE");
        User mod = new User();
        mod.setId(8L);
        mod.setEmail(MOD);
        mod.setRole("ROLE_MODERATOR");
        mod.setStatus("ACTIVE");
        when(userRepository.findByEmail(ADMIN)).thenReturn(Optional.of(admin));
        when(userRepository.findByEmail(MOD)).thenReturn(Optional.of(mod));
    }

    private Report report(long id, String targetType, long targetId) {
        Report r = new Report();
        r.setId(id);
        r.setTargetType(targetType);
        r.setTargetId(targetId);
        r.setReason("Lừa đảo");
        r.setStatus("PENDING");
        when(reportRepository.findByIdForUpdate(id)).thenReturn(Optional.of(r));
        return r;
    }

    // ---------- Báo cáo ----------

    @Test
    @DisplayName("TC-ADMIN-007 (đơn vị): Chấp nhận báo cáo bài viết → bài APPROVED bị ẩn kèm lý do, báo cáo RESOLVED, ghi 2 audit")
    void resolveReport_hidesPost() {
        Report r = report(1L, "POST", 77L);
        Post p = new Post();
        p.setId(77L);
        p.setModerationStatus("APPROVED");
        when(postRepository.findByIdForModeration(77L)).thenReturn(Optional.of(p));

        assertThat(adminService.resolveReport(1L, " resolved ", ADMIN)).endsWith("RESOLVED");
        assertThat(p.getModerationStatus()).isEqualTo("HIDDEN");
        assertThat(p.getModeratedBy()).isSameAs(admin);
        assertThat(p.getModerationNote()).isEqualTo("Bài đăng bị ẩn do báo cáo hợp lệ: Lừa đảo");
        assertThat(r.getStatus()).isEqualTo("RESOLVED");
        verify(auditService).log(eq(ADMIN), isNull(), eq("HIDE_POST_FROM_REPORT"), eq("POST"), eq(77L), eq("APPROVED"), eq("HIDDEN"));
        verify(auditService).log(eq(ADMIN), isNull(), eq("RESOLVE_REPORT"), eq("REPORT"), eq(1L), eq("PENDING"), eq("RESOLVED"));
    }

    @Test
    @DisplayName("TC-ADMIN-008: Bác báo cáo → REJECTED, bài viết giữ nguyên; báo cáo đã xử lý → không xử lý lại")
    void rejectReport() {
        Report r = report(2L, "POST", 78L);
        adminService.resolveReport(2L, "REJECTED", ADMIN);
        assertThat(r.getStatus()).isEqualTo("REJECTED");
        verify(postRepository, never()).findByIdForModeration(any());
        assertThatThrownBy(() -> adminService.resolveReport(2L, "RESOLVED", ADMIN)).hasMessage("Báo cáo đã được xử lý trước đó.");
    }

    @Test
    @DisplayName("TC-ADMIN-009: Hành động trống/lạ, người xử lý không phải Admin, báo cáo không tồn tại, size 0 → từ chối")
    void resolveReport_invalid() {
        report(3L, "USER", 5L);
        assertThatThrownBy(() -> adminService.resolveReport(3L, " ", ADMIN)).hasMessage("Vui lòng chọn hành động xử lý.");
        assertThatThrownBy(() -> adminService.resolveReport(3L, "DELETE", ADMIN)).hasMessage("Hành động chỉ được là RESOLVED hoặc REJECTED.");
        assertThatThrownBy(() -> adminService.resolveReport(3L, "RESOLVED", MOD)).hasMessage("Bạn không có quyền thực hiện thao tác này.");
        when(reportRepository.findByIdForUpdate(404L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> adminService.resolveReport(404L, "RESOLVED", ADMIN)).hasMessage("Không tìm thấy báo cáo.");
        assertThatThrownBy(() -> adminService.getPendingReports(0, 0)).hasMessage("Tham số phân trang không hợp lệ.");
        verify(reportRepository, never()).save(any());
    }

    @Test
    @DisplayName("TC-ADMIN-010: Duyệt/từ chối cảnh báo đang chờ; cảnh báo đã xử lý → từ chối xử lý lại")
    void processAlert() {
        Alert a = new Alert();
        a.setId(4L);
        a.setStatus("PENDING");
        when(alertRepository.findById(4L)).thenReturn(Optional.of(a));
        assertThat(adminService.processAlert(4L, true)).isEqualTo("Đã duyệt cảnh báo thành công");
        assertThat(a.getStatus()).isEqualTo("APPROVED");
        assertThatThrownBy(() -> adminService.processAlert(4L, false)).hasMessage("Cảnh báo đã được xử lý trước đó.");
    }

    // ---------- Bảng điều khiển ----------

    private Query nativeQuery(List<?> rows) {
        Query q = mock(Query.class);
        when(q.setParameter(anyString(), any())).thenReturn(q);
        when(q.setMaxResults(anyInt())).thenReturn(q);
        when(q.getResultList()).thenReturn(new ArrayList<>(rows));
        when(q.getSingleResult()).thenReturn(rows.isEmpty() ? 0L : rows.get(0));
        return q;
    }

    @Test
    @DisplayName("TC-ADMIN-011 (đơn vị): Bảng điều khiển: số liệu đếm, hoạt động 14 ngày (gộp lượt duyệt), hàng chờ sắp theo thời gian, tối đa 6 mục")
    void dashboard() {
        when(userRepository.count()).thenReturn(120L);
        when(userRepository.countByStatus("LOCKED")).thenReturn(3L);
        when(applicationRepository.countByVerificationStatus("PENDING")).thenReturn(2L);
        when(submissionRepository.countByStatus("PENDING")).thenReturn(5L);
        when(moderatorApplicationRepository.countByStatus("PENDING")).thenReturn(4L);

        LocalDate today = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));
        Query empty = nativeQuery(List.of());
        when(entityManager.createNativeQuery(anyString())).thenReturn(empty);
        List<Object[]> subs = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            subs.add(new Object[]{(long) (100 + i), "Cơ sở " + i, Timestamp.valueOf(LocalDateTime.of(2026, 12, 1 + i, 9, 0)), 11.9, 108.4});
        }
        Query reports = nativeQuery(List.of(7L));
        Query subApprovals = nativeQuery(List.<Object[]>of(new Object[]{Date.valueOf(today), 2L}));
        Query appApprovals = nativeQuery(List.<Object[]>of(new Object[]{Date.valueOf(today), 1L}));
        Query subQueue = nativeQuery(subs);
        Query appQueue = nativeQuery(List.<Object[]>of(new Object[]{200L, "Đơn sớm nhất", Timestamp.valueOf(LocalDateTime.of(2026, 11, 30, 8, 0))}));
        when(entityManager.createNativeQuery(contains("FROM reports"))).thenReturn(reports);
        when(entityManager.createNativeQuery(contains("WHERE status = 'APPROVED' AND reviewed_at"))).thenReturn(subApprovals);
        when(entityManager.createNativeQuery(contains("WHERE verification_status = 'APPROVED' AND reviewed_at"))).thenReturn(appApprovals);
        when(entityManager.createNativeQuery(contains("FROM partner_submissions s JOIN"))).thenReturn(subQueue);
        when(entityManager.createNativeQuery(contains("SELECT id, display_name, created_at FROM partner_applications"))).thenReturn(appQueue);

        var d = dashboardService.getDashboard();
        assertThat(d.totalUsers()).isEqualTo(120L);
        assertThat(d.lockedUsers()).isEqualTo(3L);
        assertThat(d.pendingPartnerApplications()).isEqualTo(2L);
        assertThat(d.pendingSubmissions()).isEqualTo(5L);
        assertThat(d.pendingReports()).isEqualTo(7L);
        assertThat(d.pendingModeratorApplications()).isEqualTo(4L);

        assertThat(d.activity()).hasSize(14);
        assertThat(d.activity().get(13).date()).isEqualTo(today.toString());
        assertThat(d.activity().get(13).approvals()).isEqualTo(3L);
        assertThat(d.activity().get(0).approvals()).isZero();

        assertThat(d.queue()).hasSize(6);
        assertThat(d.queue().get(0).type()).isEqualTo("APPLICATION");
        assertThat(d.queue().get(0).name()).isEqualTo("Đơn sớm nhất");
        assertThat(d.queue().get(1).createdAt()).isEqualTo("2026-12-01T09:00");
        assertThat(d.queue()).extracting(q -> q.id()).doesNotContain(105L);
    }
}
