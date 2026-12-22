package hcmute.edu.vn.backend.service;

import hcmute.edu.vn.backend.dto.NotificationDto;
import hcmute.edu.vn.backend.entity.Notification;
import hcmute.edu.vn.backend.entity.User;
import hcmute.edu.vn.backend.repository.NotificationRepository;
import hcmute.edu.vn.backend.repository.UserRepository;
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
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;

import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Mô-đun USER – kiểm thử đơn vị NotificationService: xem, đánh dấu đã đọc, xóa thông báo của mình (UC_49, AC-USER-05). */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class NotificationServiceTest {

    @Mock NotificationRepository repository;
    @Mock UserRepository userRepository;

    @InjectMocks NotificationService service;

    private User me, actor;

    @BeforeEach
    void setUp() {
        me = user(1, "lan", "ACTIVE");
        actor = user(2, "mai", "ACTIVE");
        when(userRepository.findByEmail("lan@test.com")).thenReturn(Optional.of(me));
        when(repository.findByRecipientIdOrderByEventAtDescIdDesc(anyLong(), any())).thenReturn(new PageImpl<>(List.of()));
    }

    private static User user(long id, String username, String status) {
        User u = new User();
        u.setId(id);
        u.setEmail(username + "@test.com");
        u.setUsername(username);
        u.setFullName("Tên " + username);
        u.setStatus(status);
        return u;
    }

    private static Notification notification(long id) {
        Notification n = new Notification();
        n.setId(id);
        n.setRecipientId(1L);
        n.setActorId(2L);
        n.setType(Notification.FOLLOW);
        return n;
    }

    @Test
    @DisplayName("TC-USER-021 (đơn vị): Danh sách kèm người gây ra thông báo (không lộ email) và số chưa đọc")
    void list_withActorAndUnreadCount() {
        when(repository.findByRecipientIdOrderByEventAtDescIdDesc(eq(1L), any()))
                .thenReturn(new PageImpl<>(List.of(notification(9)), PageRequest.of(0, 20), 1));
        when(userRepository.findAllById(any())).thenReturn(List.of(actor));
        when(repository.countByRecipientIdAndSeenFalse(1L)).thenReturn(1L);

        NotificationDto.PageResult page = service.list("lan@test.com", false, null, null);

        assertThat(page.unreadCount()).isEqualTo(1);
        assertThat(page.items()).singleElement().satisfies(item -> {
            assertThat(item.type()).isEqualTo("FOLLOW");
            assertThat(item.read()).isFalse();
            assertThat(item.actor().username()).isEqualTo("mai");
            assertThat(item.toString()).doesNotContain("mai@test.com");
        });
    }

    @ParameterizedTest(name = "page {0}, size {1} → page {2}, size {3}")
    @CsvSource({",,0,20", "-1,0,0,20", "2,1,2,1", "0,50,0,50", "0,51,0,50"})
    @DisplayName("TC-USER-026: Phân trang thông báo: mặc định 20, tối đa 50 (biên 50 và 51), trang âm về trang đầu")
    void pagingBoundaries(Integer page, Integer size, int expectedPage, int expectedSize) {
        service.list("lan@test.com", false, page, size);
        verify(repository).findByRecipientIdOrderByEventAtDescIdDesc(1L, PageRequest.of(expectedPage, expectedSize));
    }

    @Test
    @DisplayName("TC-USER-022 (đơn vị): Đánh dấu đã đọc một thông báo; đã đọc rồi thì không ghi lại")
    void markRead() {
        Notification n = notification(9);
        when(repository.findByIdAndRecipientId(9L, 1L)).thenReturn(Optional.of(n));

        service.markRead("lan@test.com", 9L);
        service.markRead("lan@test.com", 9L);

        assertThat(n.isSeen()).isTrue();
        verify(repository, times(1)).save(n);
    }

    @Test
    @DisplayName("TC-USER-024 (đơn vị): Đọc hoặc xóa thông báo không phải của mình → không tìm thấy")
    void foreignNotification_isNotFound() {
        when(repository.findByIdAndRecipientId(99L, 1L)).thenReturn(Optional.empty());
        when(repository.deleteOwned(99L, 1L)).thenReturn(0);

        assertThatThrownBy(() -> service.markRead("lan@test.com", 99L))
                .isInstanceOf(NoSuchElementException.class).hasMessage("Không tìm thấy thông báo.");
        assertThatThrownBy(() -> service.delete("lan@test.com", 99L))
                .isInstanceOf(NoSuchElementException.class).hasMessage("Không tìm thấy thông báo.");
        verify(repository, never()).save(any());
    }

    @Test
    @DisplayName("TC-USER-027: Tài khoản bị khóa không xem được thông báo")
    void lockedAccount_isDenied() {
        me.setStatus("LOCKED");
        assertThatThrownBy(() -> service.list("lan@test.com", false, null, null)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.unreadCount("lan@test.com")).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.markAllRead("lan@test.com")).isInstanceOf(AccessDeniedException.class);
    }
}
