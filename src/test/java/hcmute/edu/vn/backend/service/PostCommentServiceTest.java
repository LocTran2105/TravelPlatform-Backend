package hcmute.edu.vn.backend.service;

import hcmute.edu.vn.backend.dto.CommentPageResponse;
import hcmute.edu.vn.backend.dto.CommentRequest;
import hcmute.edu.vn.backend.dto.CommentResponse;
import hcmute.edu.vn.backend.entity.Post;
import hcmute.edu.vn.backend.entity.PostComment;
import hcmute.edu.vn.backend.entity.User;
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
import org.springframework.security.access.AccessDeniedException;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
 * Mô-đun SOC – kiểm thử đơn vị CommentService: bình luận 2 cấp trên bài viết (thêm, trả lời, sửa, xóa, xem theo trang).
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("AC-SOC-04 – bình luận bài viết")
class PostCommentServiceTest {

    private static final String A = "author@test.com";   // chủ bài viết
    private static final String B = "reader@test.com";   // người đọc, viết bình luận
    private static final String C = "other@test.com";    // người khác

    @Mock PostCommentRepository postCommentRepository;
    @Mock UserRepository userRepository;
    @Mock PostAccessService postAccessService;
    @Mock NotificationEvents notificationEvents;

    @InjectMocks CommentService service;

    private User a, b, c;
    private Post post, otherPost;
    private final Map<Long, PostComment> store = new HashMap<>();
    private long nextId = 100;

    private static User user(long id, String email) {
        User u = new User();
        u.setId(id);
        u.setEmail(email);
        u.setUsername("u" + id);
        u.setFullName("User " + id);
        u.setStatus("ACTIVE");
        return u;
    }

    private static Post post(long id, User owner) {
        Post p = new Post();
        p.setId(id);
        p.setUser(owner);
        p.setStatus("PUBLISHED");
        p.setModerationStatus("APPROVED");
        return p;
    }

    private PostComment comment(long id, Post p, User author, Long parentId, String status) {
        PostComment cm = new PostComment();
        cm.setId(id);
        cm.setPost(p);
        cm.setUser(author);
        cm.setParentId(parentId);
        cm.setContent("bình luận " + id);
        cm.setStatus(status);
        store.put(id, cm);
        return cm;
    }

    private static CommentRequest req(String content, Long parentId) {
        CommentRequest r = new CommentRequest();
        r.setContent(content);
        r.setParentId(parentId);
        return r;
    }

    @BeforeEach
    void setUp() {
        a = user(1, A);
        b = user(2, B);
        c = user(3, C);
        post = post(10, a);
        otherPost = post(11, c);
        for (User u : List.of(a, b, c)) {
            when(userRepository.findByEmail(u.getEmail())).thenReturn(Optional.of(u));
        }
        when(postAccessService.requireViewablePost(eq(10L), any())).thenReturn(post);
        when(postAccessService.requireViewablePost(eq(11L), any())).thenReturn(otherPost);
        when(postCommentRepository.findById(anyLong()))
                .thenAnswer(inv -> Optional.ofNullable(store.get(inv.<Long>getArgument(0))));
        when(postCommentRepository.save(any(PostComment.class))).thenAnswer(inv -> {
            PostComment cm = inv.getArgument(0);
            if (cm.getId() == null) cm.setId(nextId++);
            store.put(cm.getId(), cm);
            return cm;
        });
        when(postCommentRepository.saveAndFlush(any(PostComment.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    @DisplayName("TC-SOC-022: Người xem được bài viết bình luận → nội dung được cắt khoảng trắng, lưu và báo cho chủ bài")
    void addComment_valid() {
        CommentResponse res = service.addComment(10L, req("  Đẹp quá!  ", null), B);

        ArgumentCaptor<PostComment> saved = ArgumentCaptor.forClass(PostComment.class);
        verify(postCommentRepository).save(saved.capture());
        assertThat(saved.getValue().getContent()).isEqualTo("Đẹp quá!");
        assertThat(saved.getValue().getParentId()).isNull();
        assertThat(saved.getValue().getUser()).isSameAs(b);
        verify(notificationEvents).onCommentCreated(saved.getValue().getId());
        assertThat(res.getContent()).isEqualTo("Đẹp quá!");
        assertThat(res.isMyComment()).isTrue();
        assertThat(res.isCanDelete()).isTrue();
    }

    @Test
    @DisplayName("TC-SOC-023: Trả lời một trả lời → được gắn vào bình luận GỐC (bình luận chỉ có 2 cấp)")
    void reply_isAttachedToRoot() {
        comment(1, post, a, null, "PUBLISHED");
        comment(2, post, c, 1L, "PUBLISHED");

        service.addComment(10L, req("Đồng ý", 2L), B);

        ArgumentCaptor<PostComment> saved = ArgumentCaptor.forClass(PostComment.class);
        verify(postCommentRepository).save(saved.capture());
        assertThat(saved.getValue().getParentId()).isEqualTo(1L);
    }

    @Test
    @DisplayName("TC-SOC-024: Bình luận rỗng, chỉ khoảng trắng hoặc 1.001 ký tự → từ chối; đúng 1.000 ký tự được")
    void content_isValidated() {
        assertThatThrownBy(() -> service.addComment(10L, req(null, null), B))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("không được để trống");
        assertThatThrownBy(() -> service.addComment(10L, req("   ", null), B))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("không được để trống");
        assertThatThrownBy(() -> service.addComment(10L, req("x".repeat(1001), null), B))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("tối đa 1000 ký tự");
        verify(postCommentRepository, never()).save(any());

        service.addComment(10L, req("x".repeat(1000), null), B);
        verify(postCommentRepository).save(any(PostComment.class));
    }

    @Test
    @DisplayName("TC-SOC-025: Bài không xem được, bài bị ẩn, trả lời bình luận của bài khác hoặc bình luận đã ẩn/xóa, tài khoản bị khóa → từ chối, không lưu")
    void addComment_rejected() {
        when(postAccessService.requireViewablePost(eq(99L), any()))
                .thenThrow(new NoSuchElementException("Không tìm thấy bài viết."));
        assertThatThrownBy(() -> service.addComment(99L, req("hi", null), B))
                .isInstanceOf(NoSuchElementException.class);

        post.setModerationStatus("HIDDEN");
        assertThatThrownBy(() -> service.addComment(10L, req("hi", null), B))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("đã bị ẩn");
        post.setModerationStatus("APPROVED");

        comment(5, otherPost, c, null, "PUBLISHED");
        assertThatThrownBy(() -> service.addComment(10L, req("hi", 5L), B))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("không thuộc bài viết này");

        comment(6, post, c, null, "HIDDEN");
        comment(7, post, c, null, CommentService.STATUS_DELETED);
        assertThatThrownBy(() -> service.addComment(10L, req("hi", 6L), B))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("không còn hiển thị");
        assertThatThrownBy(() -> service.addComment(10L, req("hi", 7L), B))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("không còn hiển thị");
        assertThatThrownBy(() -> service.addComment(10L, req("hi", 404L), B))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("không tồn tại");

        b.setStatus("LOCKED");
        assertThatThrownBy(() -> service.addComment(10L, req("hi", null), B))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("không hoạt động");

        verify(postCommentRepository, never()).save(any());
        verify(notificationEvents, never()).onCommentCreated(anyLong());
    }

    @Test
    @DisplayName("TC-SOC-026: Chỉ tác giả sửa được bình luận; bình luận đã xóa → 404, đã bị ẩn → từ chối; sửa hợp lệ thì lưu nội dung mới")
    void updateComment() {
        comment(1, post, b, null, "PUBLISHED");
        comment(2, post, b, null, CommentService.STATUS_DELETED);
        comment(3, post, b, null, "HIDDEN");

        assertThatThrownBy(() -> service.updateComment(1L, req("sửa", null), A))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.updateComment(2L, req("sửa", null), B))
                .isInstanceOf(NoSuchElementException.class);
        assertThatThrownBy(() -> service.updateComment(3L, req("sửa", null), B))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("ẩn");
        assertThatThrownBy(() -> service.updateComment(1L, req(" ", null), B))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(store.get(1L).getContent()).isEqualTo("bình luận 1");

        CommentResponse res = service.updateComment(1L, req("  đã sửa ", null), B);
        assertThat(res.getContent()).isEqualTo("đã sửa");
        assertThat(store.get(1L).getContent()).isEqualTo("đã sửa");
    }

    @Test
    @DisplayName("TC-SOC-027: Tác giả bình luận hoặc chủ bài xóa được (xóa mềm DELETED); người khác → 403; bài đã xóa → 404")
    void deleteComment() {
        comment(1, post, b, null, "PUBLISHED");
        comment(2, post, b, null, "PUBLISHED");
        comment(3, post, b, null, "PUBLISHED");

        assertThatThrownBy(() -> service.deleteComment(1L, C)).isInstanceOf(AccessDeniedException.class);
        assertThat(store.get(1L).getStatus()).isEqualTo("PUBLISHED");

        service.deleteComment(1L, B);   // tác giả bình luận
        service.deleteComment(2L, A);   // chủ bài viết
        assertThat(store.get(1L).getStatus()).isEqualTo(CommentService.STATUS_DELETED);
        assertThat(store.get(2L).getStatus()).isEqualTo(CommentService.STATUS_DELETED);

        post.setStatus("DELETED");
        assertThatThrownBy(() -> service.deleteComment(3L, B)).isInstanceOf(NoSuchElementException.class);
        assertThatThrownBy(() -> service.deleteComment(404L, B)).isInstanceOf(NoSuchElementException.class);
    }

    @Test
    @DisplayName("TC-SOC-028: Xem bình luận theo trang: gốc mới nhất ở trang đầu, trả lời gom về gốc, gốc ẩn/xóa thì ẩn cả nhánh; before lấy phần cũ hơn")
    void getCommentsPage() {
        // Gốc 1 (có trả lời 2 và trả lời-của-trả-lời 3), gốc 4 bị ẩn (trả lời 5 cũng không hiện),
        // gốc 6, gốc 7 đã xóa, gốc 8; trả lời 9 của gốc 8 bị ẩn.
        comment(1, post, b, null, "PUBLISHED");
        comment(2, post, a, 1L, "PUBLISHED");
        comment(3, post, c, 2L, "PUBLISHED");
        comment(4, post, c, null, "HIDDEN");
        comment(5, post, b, 4L, "PUBLISHED");
        comment(6, post, c, null, "PUBLISHED");
        comment(7, post, c, null, CommentService.STATUS_DELETED);
        comment(8, post, b, null, "PUBLISHED");
        comment(9, post, c, 8L, "HIDDEN");
        List<Object[]> tree = new ArrayList<>();
        for (long id = 1; id <= 9; id++) {
            PostComment cm = store.get(id);
            tree.add(new Object[]{cm.getId(), cm.getParentId(), cm.getStatus()});
        }
        when(postCommentRepository.findTreeByPostId(10L)).thenReturn(tree);
        when(postCommentRepository.findAllWithUserByIdIn(any())).thenAnswer(inv -> {
            Collection<Long> ids = inv.getArgument(0);
            return ids.stream().map(store::get).toList();
        });

        CommentPageResponse first = service.getCommentsPage(10L, A, null, 2);
        assertThat(first.items()).extracting(CommentResponse::getId).containsExactly(6L, 8L);
        assertThat(first.items().get(1).getReplies()).isEmpty();          // trả lời 9 bị ẩn
        assertThat(first.hasMore()).isTrue();
        assertThat(first.nextBefore()).isEqualTo(6L);
        assertThat(first.total()).isEqualTo(5);                           // gốc 1, 6, 8 + trả lời 2, 3
        assertThat(first.items().get(0).isCanDelete()).isTrue();          // A là chủ bài
        assertThat(first.items().get(0).isMyComment()).isFalse();

        CommentPageResponse older = service.getCommentsPage(10L, A, first.nextBefore(), 2);
        assertThat(older.items()).extracting(CommentResponse::getId).containsExactly(1L);
        assertThat(older.items().get(0).getReplies()).extracting(CommentResponse::getId).containsExactly(2L, 3L);
        assertThat(older.items().get(0).getReplies()).allSatisfy(r -> assertThat(r.getParentId()).isEqualTo(1L));
        assertThat(older.hasMore()).isFalse();
        assertThat(older.nextBefore()).isNull();

        // Khách chưa đăng nhập vẫn xem được bài công khai nhưng không xóa được gì.
        CommentPageResponse guest = service.getCommentsPage(10L, null, null, null);
        assertThat(guest.items()).hasSize(3);
        assertThat(guest.items()).allSatisfy(r -> assertThat(r.isCanDelete()).isFalse());
    }
}
