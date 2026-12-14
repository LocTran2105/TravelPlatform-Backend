package hcmute.edu.vn.backend.service;

import hcmute.edu.vn.backend.dto.ModerationDto.ReportRequest;
import hcmute.edu.vn.backend.entity.ContentReport;
import hcmute.edu.vn.backend.entity.PlaceReview;
import hcmute.edu.vn.backend.entity.Post;
import hcmute.edu.vn.backend.entity.PostComment;
import hcmute.edu.vn.backend.entity.User;
import hcmute.edu.vn.backend.repository.ContentReportRepository;
import hcmute.edu.vn.backend.repository.PlaceReviewRepository;
import hcmute.edu.vn.backend.repository.PostCommentRepository;
import hcmute.edu.vn.backend.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;

import java.util.NoSuchElementException;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Mô-đun MOD – kiểm thử đơn vị ReportService (AC-MOD-01, AC-MOD-02).
 * TC-MOD-005/006 (biên mô tả 500), TC-MOD-008 (báo cáo đánh giá địa điểm),
 * TC-MOD-014/015 (biên 20 báo cáo/giờ), TC-MOD-016 (tài khoản bị khóa).
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ReportServiceTest {

    @Mock ContentReportRepository reportRepository;
    @Mock UserRepository userRepository;
    @Mock PostAccessService postAccessService;
    @Mock PostCommentRepository postCommentRepository;
    @Mock PlaceReviewRepository placeReviewRepository;

    @InjectMocks ReportService reportService;

    private User reporter;
    private User author;

    @BeforeEach
    void setUp() {
        reporter = user(2L, "b@example.com");
        author = user(1L, "a@example.com");
        when(userRepository.findByEmail("b@example.com")).thenReturn(Optional.of(reporter));
        Post post = new Post();
        post.setId(10L);
        post.setUser(author);
        when(postAccessService.requireViewablePost(10L, reporter)).thenReturn(post);
        when(postAccessService.requireViewablePost(eq(404L), any()))
                .thenThrow(new NoSuchElementException("Không tìm thấy bài viết."));
    }

    private static User user(Long id, String email) {
        User u = new User();
        u.setId(id);
        u.setEmail(email);
        u.setStatus("ACTIVE");
        return u;
    }

    private ContentReport savedReport() {
        ArgumentCaptor<ContentReport> captor = ArgumentCaptor.forClass(ContentReport.class);
        verify(reportRepository).saveAndFlush(captor.capture());
        return captor.getValue();
    }

    @Test
    @DisplayName("TC-MOD-005: Mô tả đúng 500 ký tự được chấp nhận, lưu báo cáo PENDING")
    void details500_isAccepted() {
        reportService.createReport("b@example.com", new ReportRequest("POST", 10L, "spam", "x".repeat(500)));

        ContentReport r = savedReport();
        assertThat(r.getStatus()).isEqualTo(ContentReport.PENDING);
        assertThat(r.getReasonCode()).isEqualTo("SPAM");
        assertThat(r.getReason()).hasSize(500);
        assertThat(r.getReporter()).isSameAs(reporter);
    }

    @Test
    @DisplayName("TC-MOD-006: Mô tả 501 ký tự bị từ chối, không lưu")
    void details501_isRejected() {
        assertThatThrownBy(() -> reportService.createReport("b@example.com",
                new ReportRequest("POST", 10L, "SPAM", "x".repeat(501))))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Mô tả tối đa 500 ký tự.");
        verify(reportRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("TC-MOD-008: Báo cáo đánh giá địa điểm: lưu PLACE_REVIEW, MISINFORMATION, reason = null")
    void placeReview_isReported() {
        PlaceReview review = new PlaceReview();
        review.setId(30L);
        review.setUser(author);
        review.setStatus("PUBLISHED");
        when(placeReviewRepository.findById(30L)).thenReturn(Optional.of(review));

        reportService.createReport("b@example.com", new ReportRequest("place_review", 30L, "misinformation", "  "));

        ContentReport r = savedReport();
        assertThat(r.getTargetType()).isEqualTo("PLACE_REVIEW");
        assertThat(r.getTargetId()).isEqualTo(30L);
        assertThat(r.getReasonCode()).isEqualTo("MISINFORMATION");
        assertThat(r.getReason()).isNull();
    }

    @Test
    @DisplayName("TC-MOD-014: Đã có 19 báo cáo trong giờ, báo cáo thứ 20 được chấp nhận")
    void nineteenRecent_isAccepted() {
        when(reportRepository.countByReporterIdAndCreatedAtAfter(eq(2L), any())).thenReturn(19L);
        reportService.createReport("b@example.com", new ReportRequest("POST", 10L, "SPAM", null));
        verify(reportRepository).saveAndFlush(any(ContentReport.class));
    }

    @Test
    @DisplayName("TC-MOD-015: Đã có 20 báo cáo trong giờ, báo cáo thứ 21 bị từ chối 429, không lưu")
    void twentyRecent_isRejected() {
        when(reportRepository.countByReporterIdAndCreatedAtAfter(eq(2L), any())).thenReturn(20L);
        assertThatThrownBy(() -> reportService.createReport("b@example.com",
                new ReportRequest("POST", 10L, "SPAM", null)))
                .isInstanceOf(TooManyReportsException.class);
        verify(reportRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("TC-MOD-016: Tài khoản bị khóa báo cáo bị từ chối 403, không lưu")
    void lockedReporter_isRejected() {
        reporter.setStatus("LOCKED");
        assertThatThrownBy(() -> reportService.createReport("b@example.com",
                new ReportRequest("POST", 10L, "SPAM", null)))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Tài khoản hiện không hoạt động.");
        verify(reportRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("TC-MOD-002 (đơn vị): Báo cáo bình luận, lý do viết thường được chuẩn hóa")
    void comment_isReported() {
        Post post = new Post();
        post.setId(10L);
        PostComment comment = new PostComment();
        comment.setId(20L);
        comment.setPost(post);
        comment.setUser(author);
        comment.setStatus("PUBLISHED");
        when(postCommentRepository.findById(20L)).thenReturn(Optional.of(comment));

        reportService.createReport("b@example.com", new ReportRequest("post_comment", 20L, "harassment", null));

        ContentReport r = savedReport();
        assertThat(r.getTargetType()).isEqualTo("POST_COMMENT");
        assertThat(r.getReasonCode()).isEqualTo("HARASSMENT");
    }

    @Test
    @DisplayName("TC-MOD-003/004/013 (đơn vị): Lý do sai, OTHER không mô tả, loại không hỗ trợ, thiếu id")
    void invalidRequests_areRejected() {
        assertThatThrownBy(() -> reportService.createReport("b@example.com", new ReportRequest("POST", 10L, "ABC", null)))
                .hasMessage("Vui lòng chọn lý do báo cáo.");
        assertThatThrownBy(() -> reportService.createReport("b@example.com", new ReportRequest("POST", 10L, "OTHER", " ")))
                .hasMessage("Vui lòng mô tả lý do khi chọn \"Khác\".");
        assertThatThrownBy(() -> reportService.createReport("b@example.com", new ReportRequest("TRIP", 10L, "SPAM", null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Loại nội dung không được hỗ trợ");
        assertThatThrownBy(() -> reportService.createReport("b@example.com", new ReportRequest("POST", null, "SPAM", null)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> reportService.createReport("b@example.com", null))
                .isInstanceOf(IllegalArgumentException.class);
        verify(reportRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("TC-MOD-009/010/011 (đơn vị): Báo cáo của chính mình, báo cáo trùng, bài không tồn tại")
    void ownDuplicateMissing_areRejected() {
        when(userRepository.findByEmail("a@example.com")).thenReturn(Optional.of(author));
        Post own = new Post();
        own.setId(11L);
        own.setUser(author);
        when(postAccessService.requireViewablePost(11L, author)).thenReturn(own);
        assertThatThrownBy(() -> reportService.createReport("a@example.com", new ReportRequest("POST", 11L, "SPAM", null)))
                .hasMessage("Bạn không thể báo cáo nội dung của chính mình.");

        when(reportRepository.existsByReporterIdAndTargetTypeAndTargetId(2L, "POST", 10L)).thenReturn(true);
        assertThatThrownBy(() -> reportService.createReport("b@example.com", new ReportRequest("POST", 10L, "SPAM", null)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageStartingWith("Bạn đã báo cáo nội dung này rồi");

        assertThatThrownBy(() -> reportService.createReport("b@example.com", new ReportRequest("POST", 404L, "SPAM", null)))
                .isInstanceOf(NoSuchElementException.class);
        verify(reportRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("TC-MOD-045: Người khác (chưa báo cáo) báo cáo cùng bài viết đã có báo cáo → được chấp nhận, lưu PENDING")
    void secondReporterOnSameTarget_isAccepted() {
        User other = user(3L, "c@example.com");
        when(userRepository.findByEmail("c@example.com")).thenReturn(Optional.of(other));
        Post post = new Post();
        post.setId(10L);
        post.setUser(author);
        when(postAccessService.requireViewablePost(10L, other)).thenReturn(post);
        // user b đã báo cáo bài 10; user c thì chưa
        when(reportRepository.existsByReporterIdAndTargetTypeAndTargetId(2L, "POST", 10L)).thenReturn(true);
        when(reportRepository.existsByReporterIdAndTargetTypeAndTargetId(3L, "POST", 10L)).thenReturn(false);

        reportService.createReport("c@example.com", new ReportRequest("POST", 10L, "SPAM", null));

        ContentReport r = savedReport();
        assertThat(r.getReporter()).isSameAs(other);
        assertThat(r.getTargetId()).isEqualTo(10L);
        assertThat(r.getStatus()).isEqualTo(ContentReport.PENDING);
    }

    @Test
    @DisplayName("Bình luận/đánh giá đã ẩn không báo cáo được (404); hai request cùng lúc bị UNIQUE chặn (409)")
    void hiddenTargets_andRace() {
        PostComment hidden = new PostComment();
        hidden.setId(21L);
        hidden.setStatus("HIDDEN");
        when(postCommentRepository.findById(21L)).thenReturn(Optional.of(hidden));
        assertThatThrownBy(() -> reportService.createReport("b@example.com", new ReportRequest("POST_COMMENT", 21L, "SPAM", null)))
                .isInstanceOf(NoSuchElementException.class);
        when(placeReviewRepository.findById(anyLong())).thenReturn(Optional.empty());
        assertThatThrownBy(() -> reportService.createReport("b@example.com", new ReportRequest("PLACE_REVIEW", 31L, "SPAM", null)))
                .isInstanceOf(NoSuchElementException.class);

        when(reportRepository.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("uk_report"));
        assertThatThrownBy(() -> reportService.createReport("b@example.com", new ReportRequest("POST", 10L, "SPAM", null)))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("Người dùng không tồn tại")
    void unknownUser() {
        assertThatThrownBy(() -> reportService.createReport("ghost@example.com", new ReportRequest("POST", 10L, "SPAM", null)))
                .isInstanceOf(NoSuchElementException.class);
    }
}
