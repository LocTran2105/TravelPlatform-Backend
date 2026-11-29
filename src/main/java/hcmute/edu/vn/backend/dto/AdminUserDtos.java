package hcmute.edu.vn.backend.dto;

import java.time.LocalDateTime;
import java.util.List;

/** Chi tiết người dùng và số liệu tổng quan cho trang Admin > Người dùng. */
public final class AdminUserDtos {

    private AdminUserDtos() {}

    /** Số đếm ở đầu trang (bấm vào để lọc nhanh). */
    public record Summary(long total, long active, long locked, long unverified,
                          long travellers, long partners, long moderators, long admins) {}

    /** Hoạt động của người dùng: căn cứ trước khi khóa / mở khóa. */
    public record Activity(long tripsOwned, long tripsJoined, long posts, long comments, long reviews,
                           long reportsFiled, long pendingReportsAgainst, long contentHidden) {}

    /** Đơn gần nhất (đối tác / kiểm duyệt viên), null nếu chưa nộp. */
    public record ApplicationInfo(String status, String title, LocalDateTime submittedAt) {}

    /** Một dòng lịch sử thao tác của admin trên tài khoản này. */
    public record HistoryItem(String action, String actorName, String before, String after, LocalDateTime createdAt) {}

    public record Detail(AdminUserResponse user, String lockedByName, Activity activity,
                         ApplicationInfo partnerApplication, ApplicationInfo moderatorApplication,
                         List<HistoryItem> history) {}
}
