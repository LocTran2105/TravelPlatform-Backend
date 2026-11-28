package hcmute.edu.vn.backend.service;

import hcmute.edu.vn.backend.dto.ModeratorRecruitmentDtos.ApplyRequest;
import hcmute.edu.vn.backend.dto.ModeratorRecruitmentDtos.MyApplication;
import hcmute.edu.vn.backend.dto.ModeratorRecruitmentDtos.PublicRecruitment;
import hcmute.edu.vn.backend.dto.ModeratorRecruitmentDtos.RecruitmentDetail;
import hcmute.edu.vn.backend.entity.ModeratorApplication;
import hcmute.edu.vn.backend.entity.ModeratorRecruitment;
import hcmute.edu.vn.backend.entity.User;
import hcmute.edu.vn.backend.repository.ModeratorApplicationRepository;
import hcmute.edu.vn.backend.repository.ModeratorRecruitmentRepository;
import hcmute.edu.vn.backend.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Người dùng xem bài tuyển kiểm duyệt viên, nộp / rút đơn ứng tuyển.
 * Chỉ tài khoản người dùng thường (ROLE_TRAVELLER) đang hoạt động mới nộp được đơn,
 * vì users.role chỉ giữ một vai trò.
 */
@Service
@RequiredArgsConstructor
public class ModeratorApplicationService {

    static final int MIN_MOTIVATION = 50;
    static final int MAX_TEXT = 2000;
    private static final Pattern PHONE = Pattern.compile("^[0-9+][0-9 .-]{7,19}$");
    private static final List<String> PUBLIC_STATUSES =
            List.of(ModeratorRecruitment.PUBLISHED, ModeratorRecruitment.CLOSED);

    private final ModeratorRecruitmentRepository recruitments;
    private final ModeratorApplicationRepository applications;
    private final UserRepository userRepository;

    // =====================================================================
    // XEM
    // =====================================================================

    @Transactional(readOnly = true)
    public List<PublicRecruitment> listPublic() {
        List<ModeratorRecruitment> rows = recruitments.findPublic(PUBLIC_STATUSES);
        Map<Long, Long> approved = approvedCounts(rows.stream().map(ModeratorRecruitment::getId).toList());
        LocalDateTime now = LocalDateTime.now();
        return rows.stream()
                .map(r -> toPublic(r, approved.getOrDefault(r.getId(), 0L), false, now))
                .toList();
    }

    /** Bài ưu tiên mới nhất đang nhận đơn (banner), hoặc rỗng. */
    @Transactional(readOnly = true)
    public Optional<PublicRecruitment> featured() {
        LocalDateTime now = LocalDateTime.now();
        return recruitments.findFeaturedOpen(now, PageRequest.of(0, 1)).stream().findFirst()
                .map(r -> toPublic(r, approvedCounts(List.of(r.getId())).getOrDefault(r.getId(), 0L), false, now));
    }

    /** Chi tiết bài tuyển + đơn của người đang xem (viewerEmail = null nghĩa là khách). */
    @Transactional(readOnly = true)
    public RecruitmentDetail detail(Long id, String viewerEmail) {
        ModeratorRecruitment r = requireVisible(id);
        User viewer = findUser(viewerEmail);
        return buildDetail(r, viewer);
    }

    // =====================================================================
    // NỘP / RÚT ĐƠN
    // =====================================================================

    @Transactional
    public RecruitmentDetail apply(String email, Long recruitmentId, ApplyRequest request) {
        User user = requireUser(email);
        ModeratorRecruitment r = requireVisible(recruitmentId);
        String blocked = blockReason(r, user, LocalDateTime.now());
        if (blocked != null) {
            throw new IllegalStateException(blocked);
        }

        String motivation = trim(request == null ? null : request.motivation());
        String experience = trim(request == null ? null : request.experience());
        Integer hours = request == null ? null : request.weeklyHours();
        String phone = trim(request == null ? null : request.contactPhone());

        if (motivation == null || motivation.length() < MIN_MOTIVATION) {
            throw new IllegalArgumentException("Hãy chia sẻ lý do bạn muốn làm kiểm duyệt viên (ít nhất "
                    + MIN_MOTIVATION + " ký tự).");
        }
        if (motivation.length() > MAX_TEXT) {
            throw new IllegalArgumentException("Lý do ứng tuyển tối đa " + MAX_TEXT + " ký tự.");
        }
        if (experience != null && experience.length() > MAX_TEXT) {
            throw new IllegalArgumentException("Kinh nghiệm tối đa " + MAX_TEXT + " ký tự.");
        }
        if (hours != null && (hours < 1 || hours > 168)) {
            throw new IllegalArgumentException("Số giờ mỗi tuần phải từ 1 đến 168.");
        }
        if (phone != null && !PHONE.matcher(phone).matches()) {
            throw new IllegalArgumentException("Số điện thoại không hợp lệ.");
        }

        // Đã rút đơn trước đó thì dùng lại dòng cũ (mỗi người một dòng cho mỗi bài tuyển).
        ModeratorApplication a = applications.findByRecruitment_IdAndUser_Id(r.getId(), user.getId())
                .orElseGet(ModeratorApplication::new);
        a.setRecruitment(r);
        a.setUser(user);
        a.setMotivation(motivation);
        a.setExperience(experience);
        a.setWeeklyHours(hours);
        a.setContactPhone(phone);
        a.setStatus(ModeratorApplication.PENDING);
        a.setAdminNote(null);
        a.setReviewedBy(null);
        a.setReviewedAt(null);
        a.setSubmittedAt(LocalDateTime.now());
        try {
            applications.saveAndFlush(a);
        } catch (DataIntegrityViolationException duplicate) {
            // Bấm nộp hai lần cùng lúc: lần kia đã tạo đơn.
            throw new IllegalStateException("Bạn đã nộp đơn cho bài tuyển này rồi.");
        }
        return buildDetail(r, user);
    }

    /** Rút đơn đang chờ xét. Sau khi rút vẫn nộp lại được nếu bài còn nhận đơn. */
    @Transactional
    public RecruitmentDetail withdraw(String email, Long recruitmentId) {
        User user = requireUser(email);
        ModeratorRecruitment r = recruitments.findById(recruitmentId)
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy bài tuyển."));
        ModeratorApplication a = applications.findByRecruitment_IdAndUser_Id(r.getId(), user.getId())
                .orElseThrow(() -> new NoSuchElementException("Bạn chưa nộp đơn cho bài tuyển này."));
        ModeratorApplication locked = applications.findByIdForUpdate(a.getId()).orElseThrow();
        if (!ModeratorApplication.PENDING.equals(locked.getStatus())) {
            throw new IllegalStateException("Chỉ rút được đơn đang chờ xét.");
        }
        locked.setStatus(ModeratorApplication.WITHDRAWN);
        applications.save(locked);
        return buildDetail(r, user);
    }

    // =====================================================================
    // HELPER
    // =====================================================================

    private RecruitmentDetail buildDetail(ModeratorRecruitment r, User viewer) {
        LocalDateTime now = LocalDateTime.now();
        long approved = approvedCounts(List.of(r.getId())).getOrDefault(r.getId(), 0L);
        PublicRecruitment pub = toPublic(r, approved, true, now);
        if (viewer == null) {
            return new RecruitmentDetail(pub, null, false, null);
        }
        MyApplication mine = applications.findByRecruitment_IdAndUser_Id(r.getId(), viewer.getId())
                .map(ModeratorApplicationService::toMine)
                .orElse(null);
        String blocked = blockReason(r, viewer, now);
        return new RecruitmentDetail(pub, mine, blocked == null, blocked);
    }

    /** Lý do người dùng KHÔNG nộp được đơn lúc này, hoặc null nếu nộp được. */
    private String blockReason(ModeratorRecruitment r, User user, LocalDateTime now) {
        if (!r.isAcceptingApplications(now)) {
            return "Bài tuyển này đã ngừng nhận đơn.";
        }
        if (!"ACTIVE".equalsIgnoreCase(user.getStatus())) {
            return "Tài khoản của bạn hiện không hoạt động.";
        }
        String role = user.getRole();
        if ("ROLE_MODERATOR".equals(role)) return "Bạn đã là kiểm duyệt viên.";
        if ("ROLE_ADMIN".equals(role)) return "Quản trị viên không cần ứng tuyển.";
        if (!"ROLE_TRAVELLER".equals(role)) {
            return "Tài khoản đối tác không thể ứng tuyển kiểm duyệt viên. Hãy dùng tài khoản người dùng thường.";
        }
        Optional<ModeratorApplication> existing =
                applications.findByRecruitment_IdAndUser_Id(r.getId(), user.getId());
        if (existing.isPresent()) {
            switch (existing.get().getStatus()) {
                case ModeratorApplication.PENDING:
                    return "Bạn đã nộp đơn, vui lòng chờ quản trị viên xem xét.";
                case ModeratorApplication.APPROVED:
                    return "Đơn của bạn đã được duyệt.";
                case ModeratorApplication.REJECTED:
                    return "Đơn của bạn cho bài tuyển này đã được xem xét. Bạn có thể ứng tuyển ở đợt tuyển sau.";
                default:
                    break; // WITHDRAWN: được nộp lại
            }
        }
        return null;
    }

    private ModeratorRecruitment requireVisible(Long id) {
        ModeratorRecruitment r = recruitments.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy bài tuyển."));
        if (!r.isPubliclyVisible()) {
            // Nháp / tạm ẩn: không lộ là có tồn tại.
            throw new NoSuchElementException("Bài tuyển hiện không hiển thị.");
        }
        return r;
    }

    private Map<Long, Long> approvedCounts(List<Long> ids) {
        Map<Long, Long> result = new HashMap<>();
        if (ids.isEmpty()) return result;
        for (Object[] row : applications.countByRecruitmentAndStatus(ids)) {
            if (ModeratorApplication.APPROVED.equals(row[1])) {
                result.put(((Number) row[0]).longValue(), ((Number) row[2]).longValue());
            }
        }
        return result;
    }

    private User requireUser(String email) {
        User user = findUser(email);
        if (user == null) {
            throw new AccessDeniedException("Vui lòng đăng nhập để ứng tuyển.");
        }
        return user;
    }

    private User findUser(String email) {
        if (email == null || email.isBlank()) return null;
        return userRepository.findByEmail(email).orElse(null);
    }

    private static PublicRecruitment toPublic(ModeratorRecruitment r, long approved, boolean withContent,
                                              LocalDateTime now) {
        return new PublicRecruitment(
                r.getId(), r.getTitle(), r.getSummary(), withContent ? r.getContent() : null, r.getCoverImageUrl(),
                r.getSlots(), approved, r.getDeadline(), r.getStatus(), r.isFeatured(),
                r.isAcceptingApplications(now), r.getPublishedAt());
    }

    private static MyApplication toMine(ModeratorApplication a) {
        return new MyApplication(a.getId(), a.getStatus(), a.getMotivation(), a.getExperience(), a.getWeeklyHours(),
                a.getContactPhone(),
                // Ghi chú của quản trị viên chỉ hiện khi đã có kết quả.
                ModeratorApplication.PENDING.equals(a.getStatus()) ? null : a.getAdminNote(),
                a.getSubmittedAt(), a.getReviewedAt());
    }

    private static String trim(String s) {
        if (s == null) return null;
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }
}
