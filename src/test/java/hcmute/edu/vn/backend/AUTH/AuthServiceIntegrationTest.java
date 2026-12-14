package hcmute.edu.vn.backend.AUTH;

import hcmute.edu.vn.backend.dto.SignupRequest;
import hcmute.edu.vn.backend.entity.User;
import hcmute.edu.vn.backend.repository.UserRepository;
import hcmute.edu.vn.backend.service.AuthService;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@SpringBootTest
@ActiveProfiles("test")
class AuthServiceIntegrationTest {

    @MockitoBean
    JavaMailSender mailSender;

    @Autowired AuthService authService;
    @Autowired UserRepository userRepository;
    @Autowired PasswordEncoder passwordEncoder;

    @BeforeEach
    void quietMail() {
        // Mail giả lập trả về một email rỗng để log không báo lỗi gửi mail
        when(mailSender.createMimeMessage()).thenReturn(new MimeMessage((Session) null));
    }

    /** Đăng ký một tài khoản mới qua AuthService, trả về bản ghi trong CSDL. */
    private User registerNewUser(String prefix, String rawPassword) throws Exception {
        String email = prefix + System.nanoTime() + "@test.com";
        SignupRequest req = new SignupRequest();
        req.setEmail(email);
        req.setPassword(rawPassword);
        req.setFullName("Nguoi dung kiem thu");
        authService.registerUser(req);
        return userRepository.findByEmail(email).orElseThrow();
    }

    /** Gắn token đặt lại mật khẩu với thời điểm hết hạn cho trước. */
    private String giveResetToken(User user, LocalDateTime expiry) {
        String token = UUID.randomUUID().toString();
        user.setResetPasswordToken(token);
        user.setTokenExpiryDate(expiry);
        userRepository.save(user);
        return token;
    }

    @Test
    @DisplayName("TC-AUTH-006: Đăng ký lưu mật khẩu dạng băm, tự sinh username, chưa xác minh email")
    void register_savesHashedPassword_generatesUsername_unverified() throws Exception {
        String rawPassword = "Passw0rd!";
        User saved = registerNewUser("it.user", rawPassword);

        assertThat(saved.getPasswordHash()).isNotEqualTo(rawPassword).startsWith("$2");
        assertThat(passwordEncoder.matches(rawPassword, saved.getPasswordHash())).isTrue();
        assertThat(saved.getUsername()).isNotBlank();
        assertThat(saved.isEmailVerified()).isFalse();
    }

    @Test
    @DisplayName("TC-AUTH-047: Token đặt lại mật khẩu đã hết hạn (1 giây trước) bị từ chối")
    void resetPassword_expiredToken_isRejected() throws Exception {
        User user = registerNewUser("it.reset", "Passw0rd!");
        String oldHash = user.getPasswordHash();
        String token = giveResetToken(user, LocalDateTime.now().minusSeconds(1));

        assertThatThrownBy(() -> authService.resetPassword(token, "NewPassw0rd!"))
                .hasMessageContaining("Token đã hết hạn");

        User after = userRepository.findById(user.getId()).orElseThrow();
        assertThat(after.getPasswordHash()).isEqualTo(oldHash);   // mật khẩu không đổi
    }

    @Test
    @DisplayName("Bổ sung TC-AUTH-047: Token còn hạn (1 phút nữa) đặt lại mật khẩu thành công")
    void resetPassword_validToken_changesPassword() throws Exception {
        User user = registerNewUser("it.reset", "Passw0rd!");
        String token = giveResetToken(user, LocalDateTime.now().plusMinutes(1));

        authService.resetPassword(token, "NewPassw0rd!");

        User after = userRepository.findById(user.getId()).orElseThrow();
        assertThat(passwordEncoder.matches("NewPassw0rd!", after.getPasswordHash())).isTrue();
        assertThat(after.getResetPasswordToken()).isNull();          // token dùng một lần
        assertThat(after.getPasswordChangedAt()).isNotNull();        // để vô hiệu JWT cũ (TC-049)
    }
}