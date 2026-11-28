package hcmute.edu.vn.backend.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * Bài tuyển kiểm duyệt viên do quản trị viên đăng.
 * DRAFT -> PUBLISHED <-> HIDDEN -> CLOSED. Chỉ PUBLISHED (chưa quá hạn) mới nhận đơn.
 */
@Entity
@Table(name = "moderator_recruitments")
@Getter
@Setter
@NoArgsConstructor
public class ModeratorRecruitment {

    public static final String DRAFT = "DRAFT";
    public static final String PUBLISHED = "PUBLISHED";
    public static final String HIDDEN = "HIDDEN";
    public static final String CLOSED = "CLOSED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 255)
    private String title;

    @Column(length = 500)
    private String summary;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String content;

    @Column(name = "cover_image_url", length = 500)
    private String coverImageUrl;

    /** Số lượng cần tuyển, null = không giới hạn. Chỉ để hiển thị "Đã nhận X/Y", không tự đóng. */
    private Integer slots;

    /** Hạn nộp đơn (giờ máy chủ), null = không có hạn. */
    private LocalDateTime deadline;

    @Column(nullable = false, length = 20)
    private String status = DRAFT;

    @Column(name = "is_featured", nullable = false)
    private boolean featured = false;

    @Column(name = "featured_at")
    private LocalDateTime featuredAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by")
    private User createdBy;

    /** Lần đăng đầu tiên. Khác null nghĩa là đã gửi thông báo cho người dùng. */
    @Column(name = "published_at")
    private LocalDateTime publishedAt;

    @Column(name = "created_at", insertable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", insertable = false, updatable = false)
    private LocalDateTime updatedAt;

    /** Đang nhận đơn: đang đăng và chưa quá hạn. */
    public boolean isAcceptingApplications(LocalDateTime now) {
        return PUBLISHED.equals(status) && (deadline == null || deadline.isAfter(now));
    }

    /** Người dùng xem được (đang đăng hoặc đã đóng). */
    public boolean isPubliclyVisible() {
        return PUBLISHED.equals(status) || CLOSED.equals(status);
    }
}
