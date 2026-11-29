package hcmute.edu.vn.backend.service;

import hcmute.edu.vn.backend.dto.AdminUserDtos.Activity;
import hcmute.edu.vn.backend.dto.AdminUserDtos.ApplicationInfo;
import hcmute.edu.vn.backend.dto.AdminUserDtos.Detail;
import hcmute.edu.vn.backend.dto.AdminUserDtos.HistoryItem;
import hcmute.edu.vn.backend.dto.AdminUserDtos.Summary;
import hcmute.edu.vn.backend.dto.AdminUserResponse;
import hcmute.edu.vn.backend.dto.AdminUserStatusRequest;
import hcmute.edu.vn.backend.entity.User;
import hcmute.edu.vn.backend.repository.UserRepository;

import lombok.RequiredArgsConstructor;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Admin > Người dùng: tìm kiếm, xem chi tiết hoạt động, khóa / mở khóa (kèm lý do), xác minh email thủ công.
 *
 * Không có: xem/đặt mật khẩu hộ, đổi vai trò tùy ý, xóa tài khoản (xem trang quản trị cho lý do).
 * Mọi thay đổi ghi vào partner_audit_logs với entity_type = 'USER'.
 */
@Service
@RequiredArgsConstructor
public class AdminUserService {

    public static final String ACTION_STATUS = "ADMIN_UPDATE_USER_STATUS";
    public static final String ACTION_VERIFY_EMAIL = "ADMIN_VERIFY_USER_EMAIL";

    private static final Set<String> ALLOWED_STATUSES = Set.of("ACTIVE", "LOCKED");
    private static final int MIN_REASON = 5;
    private static final int MAX_REASON = 500;
    private static final int HISTORY_LIMIT = 30;

    private final UserRepository userRepository;
    private final PartnerAuditService auditService;
    private final DemoAccountPolicy demoAccountPolicy;
    private final MailService mailService;
    private final JdbcTemplate jdbc;

    // ------------------------------------------------------------------
    // Danh sách & số liệu
    // ------------------------------------------------------------------

    @Transactional(readOnly = true)
    public Page<AdminUserResponse> getUsers(String role, String status, Boolean verified,
                                            String keyword, int page, int size) {
        validatePagination(page, size);
        Pageable pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt").and(Sort.by("id").descending()));
        return userRepository.searchUsers(
                        normalizeOptional(role),
                        normalizeOptional(status),
                        verified,
                        trimToNull(keyword),
                        pageable)
                .map(this::toResponse);
    }

    @Transactional(readOnly = true)
    public Summary getSummary() {
        return new Summary(
                userRepository.count(),
                userRepository.countByStatus("ACTIVE"),
                userRepository.countByStatus("LOCKED"),
                userRepository.countByEmailVerifiedFalse(),
                userRepository.countByRole("ROLE_TRAVELLER"),
                userRepository.countByRole("ROLE_PARTNER"),
                userRepository.countByRole("ROLE_MODERATOR"),
                userRepository.countByRole("ROLE_ADMIN"));
    }

    // ------------------------------------------------------------------
    // Chi tiết
    // ------------------------------------------------------------------

    @Transactional(readOnly = true)
    public Detail getDetail(Long userId) {
        User user = findUser(userId);
        String lockedByName = user.getLockedBy() == null ? null
                : userRepository.findById(user.getLockedBy()).map(this::displayName).orElse(null);
        return new Detail(toResponse(user), lockedByName, activityOf(userId),
                partnerApplicationOf(userId), moderatorApplicationOf(userId), historyOf(userId));
    }

    /** Đếm hoạt động trong một truy vấn (mỗi cột là một truy vấn con theo index user_id). */
    private Activity activityOf(Long id) {
        return jdbc.queryForObject("""
                SELECT
                  (SELECT COUNT(*) FROM trips WHERE user_id = ?) AS trips_owned,
                  (SELECT COUNT(*) FROM trip_members WHERE user_id = ? AND status = 'ACCEPTED' AND role <> 'OWNER') AS trips_joined,
                  (SELECT COUNT(*) FROM posts WHERE user_id = ?) AS posts,
                  (SELECT COUNT(*) FROM post_comments WHERE user_id = ?) AS comments,
                  (SELECT COUNT(*) FROM place_reviews WHERE user_id = ?) AS reviews,
                  (SELECT COUNT(*) FROM reports WHERE reporter_id = ?) AS reports_filed,
                  (SELECT COUNT(*) FROM reports r
                     WHERE r.status = 'PENDING' AND (
                           (r.target_type = 'POST' AND r.target_id IN (SELECT id FROM posts WHERE user_id = ?))
                        OR (r.target_type = 'POST_COMMENT' AND r.target_id IN (SELECT id FROM post_comments WHERE user_id = ?))
                        OR (r.target_type = 'PLACE_REVIEW' AND r.target_id IN (SELECT id FROM place_reviews WHERE user_id = ?)))
                  ) AS pending_reports_against,
                  (SELECT COUNT(*) FROM moderation_actions WHERE target_author_id = ? AND action = 'HIDE') AS content_hidden
                """,
                (rs, n) -> new Activity(rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4), rs.getLong(5),
                        rs.getLong(6), rs.getLong(7), rs.getLong(8)),
                id, id, id, id, id, id, id, id, id, id);
    }

    private ApplicationInfo partnerApplicationOf(Long id) {
        return jdbc.query("""
                SELECT verification_status, display_name, created_at
                FROM partner_applications WHERE user_id = ? ORDER BY id DESC LIMIT 1
                """,
                (rs, n) -> new ApplicationInfo(rs.getString(1), rs.getString(2), toLocal(rs.getTimestamp(3))),
                id).stream().findFirst().orElse(null);
    }

    private ApplicationInfo moderatorApplicationOf(Long id) {
        return jdbc.query("""
                SELECT a.status, r.title, a.submitted_at
                FROM moderator_applications a JOIN moderator_recruitments r ON r.id = a.recruitment_id
                WHERE a.user_id = ? ORDER BY a.submitted_at DESC, a.id DESC LIMIT 1
                """,
                (rs, n) -> new ApplicationInfo(rs.getString(1), rs.getString(2), toLocal(rs.getTimestamp(3))),
                id).stream().findFirst().orElse(null);
    }

    private List<HistoryItem> historyOf(Long id) {
        return jdbc.query("""
                SELECT l.action, u.full_name, l.before_data, l.after_data, l.created_at
                FROM partner_audit_logs l LEFT JOIN users u ON u.id = l.actor_user_id
                WHERE l.entity_type = 'USER' AND l.entity_id = ?
                ORDER BY l.id DESC LIMIT
                """ + HISTORY_LIMIT,
                (rs, n) -> new HistoryItem(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4),
                        toLocal(rs.getTimestamp(5))),
                id);
    }

    // ------------------------------------------------------------------
    // Khóa / mở khóa
    // ------------------------------------------------------------------

    @Transactional
    public AdminUserResponse updateStatus(Long userId, AdminUserStatusRequest request, String adminEmail) {
        User admin = requireAdmin(adminEmail);

        if (request == null || request.status() == null || request.status().isBlank()) {
            throw new IllegalArgumentException("Trạng thái tài khoản không được để trống.");
        }
        String newStatus = request.status().trim().toUpperCase(Locale.ROOT);
        if (!ALLOWED_STATUSES.contains(newStatus)) {
            throw new IllegalArgumentException("Trạng thái chỉ được là ACTIVE hoặc LOCKED.");
        }

        User target = findUser(userId);
        if (target.getId().equals(admin.getId()) && "LOCKED".equals(newStatus)) {
            throw new IllegalStateException("Bạn không thể tự khóa tài khoản Admin đang sử dụng.");
        }
        if ("ROLE_ADMIN".equalsIgnoreCase(target.getRole())) {
            throw new IllegalStateException("Không được thay đổi trạng thái tài khoản Admin.");
        }

        boolean locking = "LOCKED".equals(newStatus);
        String reason = locking ? requireReason(request.reason()) : null;
        String oldStatus = target.getStatus();
        if (newStatus.equalsIgnoreCase(oldStatus)) {
            // Đang khóa mà khóa lại: chỉ cập nhật lý do
            if (!locking || reason.equals(target.getLockedReason())) return toResponse(target);
        }

        Map<String, Object> before = new LinkedHashMap<>();
        before.put("status", oldStatus);
        if (target.getLockedReason() != null) before.put("reason", target.getLockedReason());

        target.setStatus(newStatus);
        if (locking) {
            target.setLockedReason(reason);
            target.setLockedAt(LocalDateTime.now());
            target.setLockedBy(admin.getId());
        } else {
            target.setLockedReason(null);
            target.setLockedAt(null);
            target.setLockedBy(null);
        }
        User saved = userRepository.save(target);

        Map<String, Object> after = new LinkedHashMap<>();
        after.put("status", newStatus);
        if (reason != null) after.put("reason", reason);
        auditService.log(adminEmail, null, ACTION_STATUS, "USER", userId, before, after);

        // Tài khoản demo (@example.com) không có hộp thư thật: không gửi
        if (!newStatus.equalsIgnoreCase(oldStatus) && !demoAccountPolicy.isDemoEmail(saved.getEmail())) {
            mailService.sendAccountStatusNotice(saved.getEmail(), saved.getFullName(), locking, reason);
        }
        return toResponse(saved);
    }

    // ------------------------------------------------------------------
    // Xác minh email thủ công
    // ------------------------------------------------------------------

    /** Người dùng thật không nhận được mã OTP (thư rác, gõ nhầm...) thì admin xác minh giúp. */
    @Transactional
    public AdminUserResponse verifyEmail(Long userId, String adminEmail) {
        requireAdmin(adminEmail);
        User target = findUser(userId);
        if (target.isEmailVerified()) return toResponse(target);
        target.setEmailVerified(true);
        User saved = userRepository.save(target);
        auditService.log(adminEmail, null, ACTION_VERIFY_EMAIL, "USER", userId,
                Map.of("emailVerified", false), Map.of("emailVerified", true));
        return toResponse(saved);
    }

    // ------------------------------------------------------------------

    private AdminUserResponse toResponse(User user) {
        return AdminUserResponse.from(user, demoAccountPolicy.isDemoEmail(user.getEmail()));
    }

    private String displayName(User user) {
        return user.getFullName() != null && !user.getFullName().isBlank() ? user.getFullName() : user.getEmail();
    }

    private User findUser(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new java.util.NoSuchElementException("Không tìm thấy người dùng."));
    }

    private static String requireReason(String reason) {
        String value = reason == null ? "" : reason.replaceAll("\\p{Cntrl}", " ").trim();
        if (value.length() < MIN_REASON) {
            throw new IllegalArgumentException("Vui lòng nhập lý do khóa (ít nhất " + MIN_REASON + " ký tự).");
        }
        return value.length() > MAX_REASON ? value.substring(0, MAX_REASON) : value;
    }

    private static LocalDateTime toLocal(Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toLocalDateTime();
    }

    private User requireAdmin(String email) {
        User admin = userRepository.findByEmail(email)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy tài khoản Admin."));
        if (!"ACTIVE".equalsIgnoreCase(admin.getStatus()) || !"ROLE_ADMIN".equalsIgnoreCase(admin.getRole())) {
            throw new IllegalStateException("Bạn không có quyền thực hiện thao tác này.");
        }
        return admin;
    }

    private void validatePagination(int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new IllegalArgumentException("Tham số phân trang không hợp lệ.");
        }
    }

    private String normalizeOptional(String value) {
        return value == null || value.isBlank() ? null : value.trim().toUpperCase(Locale.ROOT);
    }

    private String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
