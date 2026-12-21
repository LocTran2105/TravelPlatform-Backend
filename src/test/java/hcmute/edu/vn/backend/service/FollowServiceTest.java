package hcmute.edu.vn.backend.service;

import hcmute.edu.vn.backend.dto.FollowInfoResponse;
import hcmute.edu.vn.backend.entity.Follow;
import hcmute.edu.vn.backend.entity.User;
import hcmute.edu.vn.backend.repository.FollowRepository;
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
import org.springframework.dao.DataIntegrityViolationException;

import java.util.NoSuchElementException;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Mô-đun USER – kiểm thử đơn vị FollowService: theo dõi / bỏ theo dõi (UC_10, AC-USER-03)
 * và quản lý người theo dõi (UC_11, AC-USER-04).
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class FollowServiceTest {

    @Mock FollowRepository followRepository;
    @Mock UserRepository userRepository;
    @Mock NotificationEvents notificationEvents;

    @InjectMocks FollowService service;

    private User lan, mai, locked;

    private User user(long id, String username, String status) {
        User u = new User();
        u.setId(id);
        u.setEmail(username + "@test.com");
        u.setUsername(username);
        u.setStatus(status);
        when(userRepository.findByEmail(username + "@test.com")).thenReturn(Optional.of(u));
        when(userRepository.findByUsername(username)).thenReturn(Optional.of(u));
        return u;
    }

    @BeforeEach
    void setUp() {
        lan = user(1, "lan", "ACTIVE");
        mai = user(2, "mai", "ACTIVE");
        locked = user(3, "khoa", "LOCKED");
    }

    @Test
    @DisplayName("TC-USER-010 (đơn vị): Theo dõi lần đầu lưu quan hệ và báo cho người được theo dõi; username không phân biệt hoa thường")
    void follow_savesAndNotifies() {
        FollowInfoResponse info = service.follow("lan@test.com", " MAI ");

        assertThat(info.username()).isEqualTo("mai");
        verify(followRepository).saveAndFlush(any(Follow.class));
        verify(notificationEvents).onFollowed(1L, 2L);
    }

    @Test
    @DisplayName("TC-USER-012 (đơn vị): Đã theo dõi rồi thì không lưu thêm, không báo thêm")
    void followTwice_isIdempotent() {
        when(followRepository.existsByFollowerIdAndFollowedId(1L, 2L)).thenReturn(true);

        assertThat(service.follow("lan@test.com", "mai").relationship()).isEqualTo("FOLLOWING");

        verify(followRepository, never()).saveAndFlush(any());
        verifyNoInteractions(notificationEvents);
    }

    @Test
    @DisplayName("TC-USER-013/014 (đơn vị): Tự theo dõi mình, theo dõi tài khoản bị khóa hoặc không tồn tại đều bị từ chối")
    void follow_rejected() {
        assertThatThrownBy(() -> service.follow("lan@test.com", "lan"))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Bạn không thể tự theo dõi chính mình");
        assertThatThrownBy(() -> service.follow("lan@test.com", "khoa"))
                .isInstanceOf(NoSuchElementException.class).hasMessage("Không tìm thấy người dùng");
        assertThatThrownBy(() -> service.follow("lan@test.com", "khongco"))
                .isInstanceOf(NoSuchElementException.class).hasMessage("Không tìm thấy người dùng");
        verify(followRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("TC-USER-016: Hai yêu cầu theo dõi đến cùng lúc (trùng khóa) không báo lỗi, không báo trùng; tài khoản bị khóa không theo dõi được ai")
    void follow_raceAndLockedActor() {
        when(followRepository.existsByFollowerIdAndFollowedId(1L, 2L)).thenReturn(false, true);
        when(followRepository.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("duplicate"));

        assertThat(service.follow("lan@test.com", "mai").followedByMe()).isTrue();
        verifyNoInteractions(notificationEvents);

        assertThatThrownBy(() -> service.follow("khoa@test.com", "mai"))
                .isInstanceOf(IllegalStateException.class).hasMessage("Tài khoản của bạn hiện không hoạt động");
    }

    @Test
    @DisplayName("TC-USER-015 (đơn vị): Bỏ theo dõi xóa đúng quan hệ, kể cả với tài khoản đã bị khóa; chưa theo dõi thì không có gì xảy ra")
    void unfollow() {
        Follow toLocked = Follow.builder().follower(lan).followed(locked).build();
        when(followRepository.findByFollowerIdAndFollowedId(1L, 3L)).thenReturn(Optional.of(toLocked));
        when(followRepository.findByFollowerIdAndFollowedId(1L, 2L)).thenReturn(Optional.empty());

        service.unfollow("lan@test.com", "khoa");
        verify(followRepository).delete(toLocked);

        assertThat(service.unfollow("lan@test.com", "mai").relationship()).isEqualTo("NONE");
        verify(followRepository, times(1)).delete(any(Follow.class)); // chỉ lần gỡ tài khoản bị khóa ở trên
    }

    @Test
    @DisplayName("TC-USER-018 (đơn vị): Gỡ người theo dõi chỉ xóa chiều họ → mình, giữ nguyên chiều mình → họ")
    void removeFollower_onlyOneDirection() {
        Follow maiFollowsLan = Follow.builder().follower(mai).followed(lan).build();
        Follow lanFollowsMai = Follow.builder().follower(lan).followed(mai).build();
        when(followRepository.findByFollowerIdAndFollowedId(2L, 1L)).thenReturn(Optional.of(maiFollowsLan));
        when(followRepository.findByFollowerIdAndFollowedId(1L, 2L)).thenReturn(Optional.of(lanFollowsMai));

        assertThat(service.removeFollower("lan@test.com", "mai").relationship()).isEqualTo("SELF");

        verify(followRepository).delete(maiFollowsLan);
        verify(followRepository, never()).delete(lanFollowsMai);
    }
}
