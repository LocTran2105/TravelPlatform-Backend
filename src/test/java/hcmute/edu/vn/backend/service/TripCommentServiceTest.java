package hcmute.edu.vn.backend.service;

import hcmute.edu.vn.backend.dto.CommentRequest;
import hcmute.edu.vn.backend.entity.Trip;
import hcmute.edu.vn.backend.entity.TripComment;
import hcmute.edu.vn.backend.entity.User;
import hcmute.edu.vn.backend.repository.TripCommentRepository;
import hcmute.edu.vn.backend.repository.TripRepository;
import hcmute.edu.vn.backend.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.http.HttpStatus;

import java.util.List;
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
 * Mô-đun REV – kiểm thử đơn vị TripCommentService (bình luận chuyến đi, AC-REV-04, UC_31).
 * Người xem được chuyến đi (theo TripService.canView) mới đọc và viết bình luận; nội dung bắt buộc, tối đa 1.000 ký tự;
 * bình luận được trả lời phải thuộc cùng chuyến đi.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class TripCommentServiceTest {

    private static final Long TRIP_ID = 7L;
    private static final String MEMBER = "member@test.com";
    private static final String STRANGER = "stranger@test.com";

    @Mock TripCommentRepository tripCommentRepository;
    @Mock TripRepository tripRepository;
    @Mock UserRepository userRepository;
    @Mock TripService tripService;

    @InjectMocks TripCommentService service;

    private Trip trip;
    private User member, stranger;

    @BeforeEach
    void setUp() {
        trip = new Trip();
        trip.setId(TRIP_ID);
        trip.setVisibility("PRIVATE");
        member = new User();
        member.setId(2L);
        member.setEmail(MEMBER);
        stranger = new User();
        stranger.setId(9L);
        stranger.setEmail(STRANGER);
        when(tripRepository.findById(TRIP_ID)).thenReturn(Optional.of(trip));
        when(userRepository.findByEmail(MEMBER)).thenReturn(Optional.of(member));
        when(userRepository.findByEmail(STRANGER)).thenReturn(Optional.of(stranger));
        when(tripService.canView(trip, member)).thenReturn(true);
        when(tripService.canView(trip, stranger)).thenReturn(false);
        when(tripCommentRepository.save(any(TripComment.class))).thenAnswer(inv -> inv.getArgument(0));
        when(tripCommentRepository.findByTripIdAndParentCommentIsNullOrderByCreatedAtDesc(TRIP_ID)).thenReturn(List.of());
    }

    private static CommentRequest req(String content, Long parentId) {
        CommentRequest r = new CommentRequest();
        r.setContent(content);
        r.setParentId(parentId);
        return r;
    }

    private TripComment comment(long id, Trip of) {
        TripComment c = new TripComment();
        c.setId(id);
        c.setTrip(of);
        c.setUser(member);
        c.setContent("Gốc");
        when(tripCommentRepository.findById(id)).thenReturn(Optional.of(c));
        return c;
    }

    @Test
    @DisplayName("TC-REV-021 (đơn vị): Người xem được chuyến đi bình luận và trả lời → lưu; trả lời gắn với bình luận gốc")
    void viewerOfTrip_canCommentAndReply() throws Exception {
        TripComment root = comment(1L, trip);
        TripComment saved = service.addComment(TRIP_ID, req("  Lịch trình hay  ", null), MEMBER);
        assertThat(saved.getContent()).isEqualTo("Lịch trình hay");
        assertThat(saved.getUser()).isSameAs(member);

        TripComment reply = service.addComment(TRIP_ID, req("Cảm ơn", 1L), MEMBER);
        assertThat(reply.getParentComment()).isSameAs(root);
    }

    @Test
    @DisplayName("TC-REV-017 (đơn vị): Người không xem được chuyến đi (riêng tư) đọc bình luận → 404, không truy vấn bình luận")
    void stranger_cannotReadComments() {
        assertThatThrownBy(() -> service.getCommentsByTrip(TRIP_ID, STRANGER))
                .isInstanceOf(TripAccessException.class).extracting("status").isEqualTo(HttpStatus.NOT_FOUND);
        verify(tripCommentRepository, never()).findByTripIdAndParentCommentIsNullOrderByCreatedAtDesc(anyLong());
        assertThat(service.getCommentsByTrip(TRIP_ID, MEMBER)).isEmpty();
    }

    @Test
    @DisplayName("TC-REV-018 (đơn vị): Người không xem được chuyến đi (riêng tư) viết bình luận → 404, không lưu")
    void stranger_cannotComment() {
        assertThatThrownBy(() -> service.addComment(TRIP_ID, req("Spam", null), STRANGER))
                .isInstanceOf(TripAccessException.class).extracting("status").isEqualTo(HttpStatus.NOT_FOUND);
        verify(tripCommentRepository, never()).save(any());
    }

    @Test
    @DisplayName("TC-REV-019: Bình luận rỗng, chỉ khoảng trắng, hoặc 1.001 ký tự → từ chối; đúng 1.000 ký tự được")
    void content_isValidated() throws Exception {
        for (String bad : new String[]{null, "   "}) {
            assertThatThrownBy(() -> service.addComment(TRIP_ID, req(bad, null), MEMBER))
                    .hasMessage("Nội dung bình luận không được để trống.");
        }
        assertThatThrownBy(() -> service.addComment(TRIP_ID, req("a".repeat(1001), null), MEMBER))
                .hasMessage("Bình luận tối đa 1000 ký tự.");
        verify(tripCommentRepository, never()).save(any());
        assertThat(service.addComment(TRIP_ID, req("a".repeat(1000), null), MEMBER).getContent()).hasSize(1000);
    }

    @Test
    @DisplayName("TC-REV-020: Trả lời một bình luận thuộc chuyến đi khác → từ chối, không lưu")
    void replyToOtherTrip_isRejected() {
        Trip other = new Trip();
        other.setId(99L);
        comment(5L, other);
        assertThatThrownBy(() -> service.addComment(TRIP_ID, req("Trả lời chéo", 5L), MEMBER))
                .hasMessage("Bình luận được trả lời không thuộc chuyến đi này.");
        verify(tripCommentRepository, never()).save(any());
        verify(tripRepository, never()).findById(eq(99L));
    }
}
