package hcmute.edu.vn.backend.dto;

import java.time.LocalDateTime;

/**
 * DTO cho tuyển kiểm duyệt viên: quản trị viên (/api/admin/moderator-recruitments)
 * và người dùng (/api/moderator-recruitments).
 */
public final class ModeratorRecruitmentDtos {

    private ModeratorRecruitmentDtos() {}

    // ------------------------------------------------------------------
    // QUẢN TRỊ VIÊN
    // ------------------------------------------------------------------

    /** Tạo / sửa bài tuyển. publish = true khi tạo: đăng ngay (gửi thông báo). */
    public record RecruitmentRequest(
            String title,
            String summary,
            String content,
            String coverImageUrl,
            Integer slots,
            LocalDateTime deadline,
            Boolean publish
    ) {}

    public record StatusRequest(String status) {}

    public record FeaturedRequest(Boolean featured) {}

    public record RejectRequest(String note) {}

    public record ApproveRequest(String note) {}

    public record AdminRecruitment(
            Long id,
            String title,
            String summary,
            String content,
            String coverImageUrl,
            Integer slots,
            LocalDateTime deadline,
            String status,
            boolean featured,
            boolean accepting,
            LocalDateTime publishedAt,
            LocalDateTime createdAt,
            LocalDateTime updatedAt,
            String createdByName,
            long pendingCount,
            long approvedCount,
            long rejectedCount,
            long totalCount
    ) {}

    public record Applicant(
            Long id,
            String username,
            String email,
            String fullName,
            String avatar,
            String role,
            String status,
            LocalDateTime joinedAt
    ) {}

    public record AdminApplication(
            Long id,
            Long recruitmentId,
            String status,
            String motivation,
            String experience,
            Integer weeklyHours,
            String contactPhone,
            String adminNote,
            LocalDateTime submittedAt,
            LocalDateTime reviewedAt,
            String reviewedByName,
            Applicant applicant
    ) {}

    // ------------------------------------------------------------------
    // NGƯỜI DÙNG
    // ------------------------------------------------------------------

    /** Bài tuyển công khai. content = null trong danh sách, có trong trang chi tiết. */
    public record PublicRecruitment(
            Long id,
            String title,
            String summary,
            String content,
            String coverImageUrl,
            Integer slots,
            long approvedCount,
            LocalDateTime deadline,
            String status,
            boolean featured,
            boolean accepting,
            LocalDateTime publishedAt
    ) {}

    /** Đơn của chính người đang xem. */
    public record MyApplication(
            Long id,
            String status,
            String motivation,
            String experience,
            Integer weeklyHours,
            String contactPhone,
            String adminNote,
            LocalDateTime submittedAt,
            LocalDateTime reviewedAt
    ) {}

    /**
     * Trang chi tiết.
     *
     * @param canApply         người xem nộp được đơn ngay bây giờ
     * @param applyBlockedReason lý do không nộp được (null nếu canApply hoặc là khách)
     */
    public record RecruitmentDetail(
            PublicRecruitment recruitment,
            MyApplication myApplication,
            boolean canApply,
            String applyBlockedReason
    ) {}

    public record ApplyRequest(
            String motivation,
            String experience,
            Integer weeklyHours,
            String contactPhone
    ) {}
}
