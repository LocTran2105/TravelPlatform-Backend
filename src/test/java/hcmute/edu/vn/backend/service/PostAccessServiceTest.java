package hcmute.edu.vn.backend.service;

import hcmute.edu.vn.backend.entity.Post;
import hcmute.edu.vn.backend.entity.User;
import hcmute.edu.vn.backend.repository.FollowRepository;
import hcmute.edu.vn.backend.repository.PostRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.NoSuchElementException;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

/**
 * Mô-đun SOC – kiểm thử đơn vị PostAccessService.canView (quyền xem bài viết, AC-SOC-02).
 * Bảng quyết định: quyền hiển thị × quan hệ người xem với tác giả.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PostAccessServiceTest {

    @Mock PostRepository postRepository;
    @Mock FollowRepository followRepository;

    @InjectMocks PostAccessService service;

    private User author, stranger, follower, friend;

    private static User user(long id) {
        User u = new User();
        u.setId(id);
        u.setStatus("ACTIVE");
        return u;
    }

    @BeforeEach
    void setUp() {
        author = user(1);
        stranger = user(2);
        follower = user(3);
        friend = user(4);
        when(followRepository.existsByFollowerAndFollowed(follower, author)).thenReturn(true);
        when(followRepository.existsByFollowerAndFollowed(friend, author)).thenReturn(true);
        when(followRepository.existsByFollowerAndFollowed(author, friend)).thenReturn(true);
    }

    private Post post(String visibility) {
        Post p = new Post();
        p.setId(10L);
        p.setUser(author);
        p.setVisibility(visibility);
        p.setStatus("PUBLISHED");
        p.setModerationStatus("APPROVED");
        return p;
    }

    private User viewer(String type) {
        return switch (type) {
            case "AUTHOR" -> author;
            case "STRANGER" -> stranger;
            case "FOLLOWER" -> follower;
            case "FRIEND" -> friend;
            default -> null; // GUEST
        };
    }

    @ParameterizedTest(name = "{0} – {1} → {2}")
    @CsvSource({
            "PUBLIC,GUEST,true", "PUBLIC,STRANGER,true",
            "FOLLOWERS,GUEST,false", "FOLLOWERS,STRANGER,false", "FOLLOWERS,FOLLOWER,true", "FOLLOWERS,FRIEND,true",
            "FRIENDS,FOLLOWER,false", "FRIENDS,FRIEND,true",
            "PRIVATE,FRIEND,false", "PRIVATE,AUTHOR,true"
    })
    @DisplayName("TC-SOC-014: Bảng quyết định quyền xem bài theo quyền hiển thị và quan hệ với tác giả")
    void decisionTable(String visibility, String viewerType, boolean expected) {
        assertThat(service.canView(post(visibility), viewer(viewerType))).isEqualTo(expected);
    }

    @Test
    @DisplayName("TC-SOC-015: Bài đã xóa, bài bị ẩn, hoặc tác giả bị khóa → người khác không xem được; tác giả vẫn xem bài bị ẩn của mình")
    void deletedHiddenOrLockedAuthor() {
        Post deleted = post("PUBLIC");
        deleted.setStatus("DELETED");
        assertThat(service.canView(deleted, author)).isFalse();

        Post hidden = post("PUBLIC");
        hidden.setModerationStatus("HIDDEN");
        assertThat(service.canView(hidden, stranger)).isFalse();
        assertThat(service.canView(hidden, author)).isTrue();

        author.setStatus("LOCKED");
        assertThat(service.canView(post("PUBLIC"), stranger)).isFalse();
    }

    @Test
    @DisplayName("TC-SOC-016: Bài không xem được hoặc không tồn tại → cùng một lỗi 404 “Không tìm thấy bài viết.” (không lộ bài riêng tư)")
    void requireViewable_hidesExistence() {
        when(postRepository.findById(10L)).thenReturn(Optional.of(post("PRIVATE")));
        when(postRepository.findById(404L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.requireViewablePost(10L, stranger))
                .isInstanceOf(NoSuchElementException.class).hasMessage("Không tìm thấy bài viết.");
        assertThatThrownBy(() -> service.requireViewablePost(404L, stranger))
                .isInstanceOf(NoSuchElementException.class).hasMessage("Không tìm thấy bài viết.");
        assertThat(service.requireViewablePost(10L, author).getId()).isEqualTo(10L);
    }
}
