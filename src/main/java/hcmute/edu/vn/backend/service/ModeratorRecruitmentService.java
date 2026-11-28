package hcmute.edu.vn.backend.service;

import hcmute.edu.vn.backend.dto.ModeratorRecruitmentDtos.AdminApplication;
import hcmute.edu.vn.backend.dto.ModeratorRecruitmentDtos.AdminRecruitment;
import hcmute.edu.vn.backend.dto.ModeratorRecruitmentDtos.Applicant;
import hcmute.edu.vn.backend.dto.ModeratorRecruitmentDtos.RecruitmentRequest;
import hcmute.edu.vn.backend.entity.ModeratorApplication;
import hcmute.edu.vn.backend.entity.ModeratorRecruitment;
import hcmute.edu.vn.backend.entity.User;
import hcmute.edu.vn.backend.repository.ModeratorApplicationRepository;
import hcmute.edu.vn.backend.repository.ModeratorRecruitmentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Set;

/**
 * Quản trị viên quản lý bài tuyển kiểm duyệt viên và xét đơn ứng tuyển.
 * /api/admin/** đã giới hạn ROLE_ADMIN trong SecurityConfig; service kiểm tra lại lần nữa.
 */
@Service
@RequiredArgsConstructor
public class ModeratorRecruitmentService {

    static final int MAX_TITLE = 255;
    static final int MAX_SUMMARY = 500;
    static final int MAX_CONTENT = 20000;
    static final int MAX_COVER_URL = 500;
    static final int MAX_SLOTS = 1000;
    static final int MAX_NOTE = 1000;

    private static final Set<String> TARGET_STATUSES = Set.of(
            ModeratorRecruitment.PUBLISHED, ModeratorRecruitment.HIDDEN, ModeratorRecruitment.CLOSED);

    private final ModeratorRecruitmentRepository recruitments;
    private final ModeratorApplicationRepository applications;
    private final AdminModeratorService moderatorService;
    private final PartnerAuditService auditService;
    private final NotificationEvents notificationEvents;
    private final MailService mailService;

    // =====================================================================
    // BÀI TUYỂN
    // =====================================================================

    @Transactional(readOnly = true)
    public List<AdminRecruitment> list(String adminEmail) {
        moderatorService.requireAdmin(adminEmail);
        List<ModeratorRecruitment> rows = recruitments.findAllForAdmin();
        Map<Long, Map<String, Long>> counts = countsByStatus(rows.stream().map(ModeratorRecruitment::getId).toList());
        LocalDateTime now = LocalDateTime.now();
        return rows.stream().map(r -> toAdmin(r, counts.getOrDefault(r.getId(), Map.of()), now)).toList();
    }

    @Transactional
    public AdminRecruitment create(String adminEmail, RecruitmentRequest request) {
        User admin = moderatorService.requireAdmin(adminEmail);
        ModeratorRecruitment r = new ModeratorRecruitment();
        apply(r, request);
        r.setCreatedBy(admin);
        r.setStatus(ModeratorRecruitment.DRAFT);
        r = recruitments.save(r);
        auditService.log(adminEmail, null, "MOD_RECRUIT_CREATE", "MOD_RECRUITMENT", r.getId(), null, r.getTitle());

        if (request != null && Boolean.TRUE.equals(request.publish())) {
            publish(adminEmail, r);
        }
        return single(r);
    }

    @Transactional
    public AdminRecruitment update(String adminEmail, Long id, RecruitmentRequest request) {
        moderatorService.requireAdmin(adminEmail);
        ModeratorRecruitment r = lock(id);
        apply(r, request);
        recruitments.save(r);
        auditService.log(adminEmail, null, "MOD_RECRUIT_UPDATE", "MOD_RECRUITMENT", r.getId(), null, r.getTitle());
        return single(r);
    }

    /**
     * Đổi trạng thái: PUBLISHED (đăng / hiện lại / mở lại), HIDDEN (tạm ẩn), CLOSED (đóng nhận đơn).
     * Lần đăng ĐẦU TIÊN gửi thông báo cho người dùng; ẩn rồi đăng lại không gửi nữa.
     */
    @Transactional
    public AdminRecruitment changeStatus(String adminEmail, Long id, String status) {
        moderatorService.requireAdmin(adminEmail);
        String target = status == null ? "" : status.trim().toUpperCase();
        if (!TARGET_STATUSES.contains(target)) {
            throw new IllegalArgumentException("Trạng thái không hợp lệ.");
        }
        ModeratorRecruitment r = lock(id);
        String old = r.getStatus();
        if (old.equals(target)) {
            return single(r);
        }
        if (ModeratorRecruitment.DRAFT.equals(old) && !ModeratorRecruitment.PUBLISHED.equals(target)) {
            throw new IllegalStateException("Bài nháp chỉ có thể được đăng.");
        }

        if (ModeratorRecruitment.PUBLISHED.equals(target)) {
            if (r.getDeadline() != null && !r.getDeadline().isAfter(LocalDateTime.now())) {
                throw new IllegalStateException("Hạn nộp đơn đã qua. Hãy sửa hạn nộp trước khi đăng.");
            }
            publish(adminEmail, r);
        } else {
            r.setStatus(target);
            // Bài không còn đăng thì không còn là bài ưu tiên.
            r.setFeatured(false);
            r.setFeaturedAt(null);
            recruitments.save(r);
            auditService.log(adminEmail, null, "MOD_RECRUIT_STATUS", "MOD_RECRUITMENT", r.getId(), old, target);
        }
        return single(r);
    }

    /** Bật / tắt ưu tiên (banner ở trang chủ / Cộng đồng). Chỉ bài đang đăng mới bật được. */
    @Transactional
    public AdminRecruitment setFeatured(String adminEmail, Long id, Boolean featured) {
        moderatorService.requireAdmin(adminEmail);
        ModeratorRecruitment r = lock(id);
        boolean on = Boolean.TRUE.equals(featured);
        if (on && !ModeratorRecruitment.PUBLISHED.equals(r.getStatus())) {
            throw new IllegalStateException("Chỉ bài đang đăng mới được ưu tiên hiển thị.");
        }
        r.setFeatured(on);
        r.setFeaturedAt(on ? LocalDateTime.now() : null);
        recruitments.save(r);
        auditService.log(adminEmail, null, "MOD_RECRUIT_FEATURE", "MOD_RECRUITMENT", r.getId(), null, on);
        return single(r);
    }

    /** Chỉ xóa được bài nháp chưa có đơn; bài đã đăng thì dùng "Tạm ẩn" hoặc "Đóng". */
    @Transactional
    public void delete(String adminEmail, Long id) {
        moderatorService.requireAdmin(adminEmail);
        ModeratorRecruitment r = lock(id);
        if (!ModeratorRecruitment.DRAFT.equals(r.getStatus())) {
            throw new IllegalStateException("Chỉ xóa được bài nháp. Bài đã đăng hãy tạm ẩn hoặc đóng nhận đơn.");
        }
        if (applications.countByRecruitment_Id(r.getId()) > 0) {
            throw new IllegalStateException("Bài tuyển đã có đơn ứng tuyển nên không thể xóa.");
        }
        recruitments.delete(r);
        auditService.log(adminEmail, null, "MOD_RECRUIT_DELETE", "MOD_RECRUITMENT", id, r.getTitle(), null);
    }

    // =====================================================================
    // ĐƠN ỨNG TUYỂN
    // =====================================================================

    @Transactional(readOnly = true)
    public List<AdminApplication> listApplications(String adminEmail, Long recruitmentId, String status) {
        moderatorService.requireAdmin(adminEmail);
        if (!recruitments.existsById(recruitmentId)) {
            throw new NoSuchElementException("Không tìm thấy bài tuyển.");
        }
        String filter = status == null || status.isBlank() ? null : status.trim().toUpperCase();
        return applications.findForAdmin(recruitmentId, filter).stream().map(ModeratorRecruitmentService::toAdmin).toList();
    }

    /** Duyệt đơn: cấp ROLE_MODERATOR cho người nộp và gửi thông báo. */
    @Transactional
    public AdminApplication approve(String adminEmail, Long applicationId, String note) {
        User admin = moderatorService.requireAdmin(adminEmail);
        ModeratorApplication a = lockPendingApplication(applicationId);

        // Kiểm tra vai trò / trạng thái tài khoản và cấp quyền (ném lỗi rõ ràng nếu không còn đủ điều kiện).
        moderatorService.promoteToModerator(adminEmail, a.getUser().getId());

        a.setStatus(ModeratorApplication.APPROVED);
        a.setAdminNote(cleanNote(note));
        a.setReviewedBy(admin);
        a.setReviewedAt(LocalDateTime.now());
        applications.save(a);
        auditService.log(adminEmail, null, "MOD_APP_APPROVE", "MOD_APPLICATION", a.getId(),
                ModeratorApplication.PENDING, ModeratorApplication.APPROVED);

        notificationEvents.onModeratorApplicationReviewed(true, a.getId(), a.getUser().getId(),
                a.getRecruitment().getId(), a.getAdminNote());
        sendResultMailAfterCommit(a, true);
        return toAdmin(a);
    }

    /** Từ chối đơn (bắt buộc lý do) và gửi thông báo kèm lý do. */
    @Transactional
    public AdminApplication reject(String adminEmail, Long applicationId, String note) {
        User admin = moderatorService.requireAdmin(adminEmail);
        String reason = cleanNote(note);
        if (reason == null) {
            throw new IllegalArgumentException("Vui lòng nhập lý do từ chối để người ứng tuyển được biết.");
        }
        ModeratorApplication a = lockPendingApplication(applicationId);
        a.setStatus(ModeratorApplication.REJECTED);
        a.setAdminNote(reason);
        a.setReviewedBy(admin);
        a.setReviewedAt(LocalDateTime.now());
        applications.save(a);
        auditService.log(adminEmail, null, "MOD_APP_REJECT", "MOD_APPLICATION", a.getId(),
                ModeratorApplication.PENDING, ModeratorApplication.REJECTED);

        notificationEvents.onModeratorApplicationReviewed(false, a.getId(), a.getUser().getId(),
                a.getRecruitment().getId(), reason);
        sendResultMailAfterCommit(a, false);
        return toAdmin(a);
    }

    // =====================================================================
    // HELPER
    // =====================================================================

    private void publish(String adminEmail, ModeratorRecruitment r) {
        String old = r.getStatus();
        boolean firstPublish = r.getPublishedAt() == null;
        r.setStatus(ModeratorRecruitment.PUBLISHED);
        if (firstPublish) {
            r.setPublishedAt(LocalDateTime.now());
        }
        recruitments.save(r);
        auditService.log(adminEmail, null, "MOD_RECRUIT_STATUS", "MOD_RECRUITMENT", r.getId(),
                old, ModeratorRecruitment.PUBLISHED);
        if (firstPublish) {
            // Gửi sau khi commit; mỗi người dùng chỉ nhận một lần (khóa chống trùng theo bài tuyển).
            notificationEvents.onModeratorRecruitmentPublished(r.getId(),
                    r.getSummary() != null && !r.getSummary().isBlank() ? r.getTitle() + " - " + r.getSummary() : r.getTitle());
        }
    }

    /**
     * Email kết quả cho người nộp đơn. Chỉ gửi SAU KHI commit (duyệt / từ chối bị rollback thì không có email);
     * MailService gửi trên luồng riêng và chỉ ghi log khi lỗi. Tài khoản không hoạt động thì không gửi.
     */
    private void sendResultMailAfterCommit(ModeratorApplication a, boolean approved) {
        User applicant = a.getUser();
        if (applicant == null || applicant.getEmail() == null || applicant.getEmail().isBlank()
                || !"ACTIVE".equalsIgnoreCase(applicant.getStatus())) {
            return;
        }
        // Lấy dữ liệu ngay trong transaction (sau commit không còn nạp lazy được).
        MailService.ModeratorResultMail mail = new MailService.ModeratorResultMail(
                applicant.getEmail(),
                applicant.getFullName(),
                approved,
                a.getRecruitment().getTitle(),
                a.getRecruitment().getId(),
                a.getAdminNote());
        Runnable send = () -> mailService.sendModeratorApplicationResult(mail);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    send.run();
                }
            });
        } else {
            send.run();
        }
    }

    private ModeratorRecruitment lock(Long id) {
        return recruitments.findByIdForUpdate(id)
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy bài tuyển."));
    }

    private ModeratorApplication lockPendingApplication(Long id) {
        ModeratorApplication a = applications.findByIdForUpdate(id)
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy đơn ứng tuyển."));
        if (!ModeratorApplication.PENDING.equals(a.getStatus())) {
            throw new IllegalStateException(ModeratorApplication.WITHDRAWN.equals(a.getStatus())
                    ? "Người ứng tuyển đã rút đơn."
                    : "Đơn này đã được xử lý.");
        }
        return a;
    }

    /** Kiểm tra và gán dữ liệu từ form. */
    private static void apply(ModeratorRecruitment r, RecruitmentRequest req) {
        if (req == null) {
            throw new IllegalArgumentException("Thiếu nội dung bài tuyển.");
        }
        String title = trim(req.title());
        String content = trim(req.content());
        if (title == null) throw new IllegalArgumentException("Vui lòng nhập tiêu đề.");
        if (title.length() > MAX_TITLE) throw new IllegalArgumentException("Tiêu đề tối đa " + MAX_TITLE + " ký tự.");
        if (content == null) throw new IllegalArgumentException("Vui lòng nhập nội dung bài tuyển.");
        if (content.length() > MAX_CONTENT) throw new IllegalArgumentException("Nội dung tối đa " + MAX_CONTENT + " ký tự.");

        String summary = trim(req.summary());
        if (summary != null && summary.length() > MAX_SUMMARY) {
            throw new IllegalArgumentException("Mô tả ngắn tối đa " + MAX_SUMMARY + " ký tự.");
        }
        String cover = trim(req.coverImageUrl());
        if (cover != null && (cover.length() > MAX_COVER_URL || !cover.startsWith("https://"))) {
            throw new IllegalArgumentException("Ảnh bìa không hợp lệ.");
        }
        Integer slots = req.slots();
        if (slots != null && (slots < 1 || slots > MAX_SLOTS)) {
            throw new IllegalArgumentException("Số lượng cần tuyển phải từ 1 đến " + MAX_SLOTS + ".");
        }
        LocalDateTime deadline = req.deadline();
        if (deadline != null && !deadline.isAfter(LocalDateTime.now())
                && !deadline.equals(r.getDeadline())) {
            throw new IllegalArgumentException("Hạn nộp đơn phải ở tương lai.");
        }

        r.setTitle(title);
        r.setSummary(summary);
        r.setContent(content);
        r.setCoverImageUrl(cover);
        r.setSlots(slots);
        r.setDeadline(deadline);
    }

    private AdminRecruitment single(ModeratorRecruitment r) {
        Map<Long, Map<String, Long>> counts = countsByStatus(List.of(r.getId()));
        return toAdmin(r, counts.getOrDefault(r.getId(), Map.of()), LocalDateTime.now());
    }

    private Map<Long, Map<String, Long>> countsByStatus(List<Long> ids) {
        Map<Long, Map<String, Long>> result = new HashMap<>();
        if (ids.isEmpty()) return result;
        for (Object[] row : applications.countByRecruitmentAndStatus(ids)) {
            result.computeIfAbsent(((Number) row[0]).longValue(), k -> new HashMap<>())
                    .put((String) row[1], ((Number) row[2]).longValue());
        }
        return result;
    }

    private static AdminRecruitment toAdmin(ModeratorRecruitment r, Map<String, Long> counts, LocalDateTime now) {
        long pending = counts.getOrDefault(ModeratorApplication.PENDING, 0L);
        long approved = counts.getOrDefault(ModeratorApplication.APPROVED, 0L);
        long rejected = counts.getOrDefault(ModeratorApplication.REJECTED, 0L);
        long total = counts.values().stream().mapToLong(Long::longValue).sum()
                - counts.getOrDefault(ModeratorApplication.WITHDRAWN, 0L);
        User creator = r.getCreatedBy();
        return new AdminRecruitment(
                r.getId(), r.getTitle(), r.getSummary(), r.getContent(), r.getCoverImageUrl(), r.getSlots(),
                r.getDeadline(), r.getStatus(), r.isFeatured(), r.isAcceptingApplications(now),
                r.getPublishedAt(), r.getCreatedAt(), r.getUpdatedAt(),
                creator != null ? creator.getFullName() : null,
                pending, approved, rejected, total);
    }

    private static AdminApplication toAdmin(ModeratorApplication a) {
        User u = a.getUser();
        User reviewer = a.getReviewedBy();
        return new AdminApplication(
                a.getId(), a.getRecruitment().getId(), a.getStatus(), a.getMotivation(), a.getExperience(),
                a.getWeeklyHours(), a.getContactPhone(), a.getAdminNote(), a.getSubmittedAt(), a.getReviewedAt(),
                reviewer != null ? reviewer.getFullName() : null,
                new Applicant(u.getId(), u.getUsername(), u.getEmail(), u.getFullName(), u.getAvatar(),
                        u.getRole(), u.getStatus(), u.getCreatedAt()));
    }

    private static String cleanNote(String note) {
        String v = trim(note);
        if (v == null) return null;
        return v.length() > MAX_NOTE ? v.substring(0, MAX_NOTE) : v;
    }

    private static String trim(String s) {
        if (s == null) return null;
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }
}
