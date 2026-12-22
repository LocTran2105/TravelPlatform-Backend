package hcmute.edu.vn.backend.service;

import hcmute.edu.vn.backend.dto.UpdateProfileRequest;
import hcmute.edu.vn.backend.dto.UserMinimalDTO;
import hcmute.edu.vn.backend.dto.UserProfileDTO;
import hcmute.edu.vn.backend.entity.EmailVerificationCode;
import hcmute.edu.vn.backend.entity.User;
import hcmute.edu.vn.backend.repository.FollowRepository;
import hcmute.edu.vn.backend.repository.UserRepository;
import hcmute.edu.vn.backend.security.JwtUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Mô-đun AUTH – UserService: hồ sơ (AC-AUTH-04, AC-AUTH-11) và đổi mật khẩu (AC-AUTH-14) ở tầng đơn vị.
 * TC-AUTH-011 → 015 (quy tắc username 3–10 ký tự), TC-AUTH-032/034, TC-AUTH-049/050/051.
 * Mô-đun USER – trang cá nhân người khác (AC-USER-01): TC-USER-002.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class UserServiceTest {

    @Mock UserRepository userRepository;
    @Mock PasswordEncoder passwordEncoder;
    @Mock FollowRepository followRepository;
    @Mock VerificationCodeService verificationCodeService;
    @Mock MailService mailService;
    @Mock JwtUtils jwtUtils;
    @Mock CloudinaryService cloudinaryService;

    @InjectMocks UserService userService;

    private User userA;
    private User userB;

    @BeforeEach
    void setUp() {
        userA = user(1L, "a@test.com", "usera");
        userB = user(2L, "b@test.com", "userb");
        when(userRepository.findByEmail("a@test.com")).thenReturn(Optional.of(userA));
        when(userRepository.findByEmail("b@test.com")).thenReturn(Optional.of(userB));
        when(userRepository.findByUsername(anyString())).thenReturn(Optional.empty());
        when(userRepository.findByUsername("userb")).thenReturn(Optional.of(userB));
        when(userRepository.findByUsername("usera")).thenReturn(Optional.of(userA));
        when(passwordEncoder.matches(anyString(), anyString()))
                .thenAnswer(inv -> ("hash:" + inv.getArgument(0)).equals(inv.getArgument(1)));
        when(passwordEncoder.encode(anyString())).thenAnswer(inv -> "hash:" + inv.getArgument(0));
    }

    private static User user(Long id, String email, String username) {
        User u = new User();
        u.setId(id);
        u.setEmail(email);
        u.setUsername(username);
        u.setFullName("Tên " + username);
        u.setPasswordHash("hash:Passw0rd!");
        u.setRole("ROLE_TRAVELLER");
        return u;
    }

    private static UpdateProfileRequest profile(String fullName, String phone, String username) {
        UpdateProfileRequest r = new UpdateProfileRequest();
        r.setFullName(fullName);
        r.setPhoneNumber(phone);
        r.setUsername(username);
        return r;
    }

    // ------------------------------------------------------------------ AC-AUTH-04

    @ParameterizedTest(name = "TC-AUTH-011 [{index}] username \"{0}\" hợp lệ")
    @ValueSource(strings = {"abc", "ua123456", "a.b_c-d123", "ABCDEFGHIJ"})
    @DisplayName("TC-AUTH-011: Username hợp lệ 3–10 ký tự được lưu dạng chữ thường")
    void validUsername(String username) throws Exception {
        userService.updateProfile("a@test.com", profile("User A", null, username));
        assertThat(userA.getUsername()).isEqualTo(username.toLowerCase());
        verify(userRepository).save(userA);
    }

    @ParameterizedTest(name = "TC-AUTH-012/014/015 [{index}] username \"{0}\" bị từ chối")
    @ValueSource(strings = {"user a", "ab", "abcdefghijk", ".abc", "abc-", "ab@c"})
    @DisplayName("TC-AUTH-012/014/015: Username có khoảng trắng, 2 ký tự, 11 ký tự, sai ký tự đầu/cuối bị từ chối")
    void invalidUsername(String username) {
        assertThatThrownBy(() -> userService.updateProfile("a@test.com", profile("User A", null, username)))
                .hasMessageStartingWith("Username dài 3-10 ký tự");
        assertThat(userA.getUsername()).isEqualTo("usera");
        verify(userRepository, never()).save(any());
    }

    @Test
    @DisplayName("TC-AUTH-013: Username trùng người khác (khác hoa thường) bị từ chối")
    void duplicateUsername() {
        assertThatThrownBy(() -> userService.updateProfile("a@test.com", profile("User A", null, "USERB")))
                .hasMessage("Username này đã có người sử dụng");
        verify(userRepository, never()).save(any());
    }

    // ------------------------------------------------------------------ AC-AUTH-11

    @Test
    @DisplayName("TC-AUTH-032 (đơn vị): Sửa họ tên, số điện thoại; giữ username; số rỗng thành null")
    void updateNameAndPhone() throws Exception {
        when(userRepository.findByPhoneNumber("0901234567")).thenReturn(Optional.empty());
        userService.updateProfile("a@test.com", profile("  Nguyễn Văn A  ", "0901234567", "usera"));
        assertThat(userA.getFullName()).isEqualTo("Nguyễn Văn A");
        assertThat(userA.getPhoneNumber()).isEqualTo("0901234567");
        userService.updateProfile("a@test.com", profile("A", "  ", null));
        assertThat(userA.getPhoneNumber()).isNull();
        assertThat(userA.getUsername()).isEqualTo("usera");
    }

    @Test
    @DisplayName("Hồ sơ: họ tên rỗng / quá 150 ký tự, số điện thoại dài / trùng bị từ chối")
    void profileValidation() {
        when(userRepository.findByPhoneNumber("0909")).thenReturn(Optional.of(userB));
        assertThatThrownBy(() -> userService.updateProfile("a@test.com", profile(" ", null, null)))
                .hasMessage("Họ và tên không được để trống");
        assertThatThrownBy(() -> userService.updateProfile("a@test.com", profile("x".repeat(151), null, null)))
                .hasMessage("Họ và tên quá dài");
        assertThatThrownBy(() -> userService.updateProfile("a@test.com", profile("A", "1".repeat(21), null)))
                .hasMessage("Số điện thoại không hợp lệ");
        assertThatThrownBy(() -> userService.updateProfile("a@test.com", profile("A", "0909", null)))
                .hasMessage("Số điện thoại đã được sử dụng");
        assertThatThrownBy(() -> userService.updateProfile("ghost@test.com", profile("A", null, null)))
                .hasMessage("Không tìm thấy người dùng");
        verify(userRepository, never()).save(any());
    }

    @Test
    @DisplayName("TC-AUTH-034 (đơn vị): Hồ sơ của mình không có mật khẩu; hồ sơ công khai người khác không có email")
    void profilesDoNotLeak() throws Exception {
        UserProfileDTO mine = userService.getUserProfile("a@test.com");
        assertThat(mine.getEmail()).isEqualTo("a@test.com");
        assertThat(mine.toString()).doesNotContain("hash:");

        when(followRepository.existsByFollowerAndFollowed(userA, userB)).thenReturn(true);
        UserMinimalDTO other = userService.getPublicProfile("userb", "a@test.com");
        assertThat(other.getUsername()).isEqualTo("userb");
        assertThat(other.toString()).doesNotContain("b@test.com").doesNotContain("hash:");
        assertThat(other.isFollowedByMe()).isTrue();
        assertThat(other.isFollowingMe()).isFalse();
        assertThat(userService.getPublicProfile("userb", null).isFollowedByMe()).isFalse();
        assertThatThrownBy(() -> userService.getPublicProfile("nobody", null)).isInstanceOf(Exception.class);
    }

    // ------------------------------------------------------------------ UC_08, AC-USER-01

    @Test
    @DisplayName("TC-USER-002: Trang cá nhân người khác báo đúng quan hệ theo dõi hai chiều; xem chính mình hoặc chưa đăng nhập thì không có quan hệ")
    void publicProfile_followFlags() throws Exception {
        when(followRepository.existsByFollowerAndFollowed(userA, userB)).thenReturn(true);
        when(followRepository.existsByFollowerAndFollowed(userB, userA)).thenReturn(true);

        UserMinimalDTO friend = userService.getPublicProfile("userb", "a@test.com");
        assertThat(friend.isFollowedByMe()).isTrue();
        assertThat(friend.isFollowingMe()).isTrue();

        UserMinimalDTO guestView = userService.getPublicProfile("userb", null);
        assertThat(guestView.isFollowedByMe()).isFalse();
        assertThat(guestView.isFollowingMe()).isFalse();

        UserMinimalDTO self = userService.getPublicProfile("usera", "a@test.com");
        assertThat(self.isFollowedByMe()).isFalse();
        assertThat(self.isFollowingMe()).isFalse();
    }

    @Test
    @DisplayName("Gỡ ảnh đại diện (file = null) đặt avatar null")
    void removeAvatar() throws Exception {
        userA.setAvatar("http://img");
        assertThat(userService.updateAvatar("a@test.com", null)).isNull();
        assertThat(userA.getAvatar()).isNull();
    }

    // ------------------------------------------------------------------ AC-AUTH-14

    @Test
    @DisplayName("TC-AUTH-049/050 (đơn vị): Mật khẩu cũ sai, mật khẩu mới 7 ký tự, trùng mật khẩu cũ bị từ chối")
    void requestChange_rejections() throws Exception {
        assertThatThrownBy(() -> userService.requestPasswordChange("a@test.com", "Wrong123!", "NewPassw0rd!"))
                .hasMessage("Mật khẩu hiện tại không chính xác");
        assertThatThrownBy(() -> userService.requestPasswordChange("a@test.com", null, "NewPassw0rd!"))
                .hasMessage("Mật khẩu hiện tại không chính xác");
        assertThatThrownBy(() -> userService.requestPasswordChange("a@test.com", "Passw0rd!", "Abc123!"))
                .isInstanceOf(Exception.class);
        assertThatThrownBy(() -> userService.requestPasswordChange("a@test.com", "Passw0rd!", "Passw0rd!"))
                .hasMessage("Mật khẩu mới phải khác mật khẩu hiện tại");
        verify(verificationCodeService, never()).sendCode(any(), anyString(), anyString());
        assertThat(userA.getPasswordHash()).isEqualTo("hash:Passw0rd!");
    }

    @Test
    @DisplayName("TC-AUTH-051/052 (đơn vị): Gửi mã kèm mật khẩu mới đã băm; xác nhận đúng mã đổi mật khẩu, cấp token mới")
    void changePassword_flow() throws Exception {
        userService.requestPasswordChange("a@test.com", "Passw0rd!", "NewPassw0rd!");
        verify(verificationCodeService).sendCode(userA, EmailVerificationCode.CHANGE_PASSWORD, "hash:NewPassw0rd!");

        EmailVerificationCode record = new EmailVerificationCode();
        record.setPendingPasswordHash("hash:NewPassw0rd!");
        when(verificationCodeService.consume(1L, EmailVerificationCode.CHANGE_PASSWORD, "123456")).thenReturn(record);
        when(verificationCodeService.consume(1L, EmailVerificationCode.CHANGE_PASSWORD, "000000"))
                .thenThrow(new Exception("Mã xác nhận không đúng"));
        when(jwtUtils.generateJwtTokenFromEmail("a@test.com")).thenReturn("new-jwt");

        assertThatThrownBy(() -> userService.confirmPasswordChange("a@test.com", "000000"))
                .hasMessage("Mã xác nhận không đúng");
        assertThat(userA.getPasswordHash()).isEqualTo("hash:Passw0rd!");

        assertThat(userService.confirmPasswordChange("a@test.com", "123456")).isEqualTo("new-jwt");
        assertThat(userA.getPasswordHash()).isEqualTo("hash:NewPassw0rd!");
        assertThat(userA.getPasswordChangedAt()).isNotNull();
        verify(mailService).sendPasswordChangedNotice(eq("a@test.com"), any());
    }

    @Test
    @DisplayName("Gửi lại mã đổi mật khẩu: chỉ khi đang có yêu cầu chờ")
    void resendChangeCode() throws Exception {
        assertThatThrownBy(() -> userService.resendPasswordChangeCode("a@test.com"))
                .hasMessageStartingWith("Không có yêu cầu đổi mật khẩu nào đang chờ");
        EmailVerificationCode pending = new EmailVerificationCode();
        pending.setPendingPasswordHash("hash:NewPassw0rd!");
        when(verificationCodeService.findPending(1L, EmailVerificationCode.CHANGE_PASSWORD)).thenReturn(pending);
        userService.resendPasswordChangeCode("a@test.com");
        verify(verificationCodeService).sendCode(userA, EmailVerificationCode.CHANGE_PASSWORD, "hash:NewPassw0rd!");

        EmailVerificationCode broken = new EmailVerificationCode();
        when(verificationCodeService.consume(1L, EmailVerificationCode.CHANGE_PASSWORD, "111111")).thenReturn(broken);
        assertThatThrownBy(() -> userService.confirmPasswordChange("a@test.com", "111111"))
                .hasMessageStartingWith("Yêu cầu đổi mật khẩu không hợp lệ");
    }
}
