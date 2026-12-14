package hcmute.edu.vn.backend.service;

import hcmute.edu.vn.backend.dto.AuthResponse;
import hcmute.edu.vn.backend.dto.LoginRequest;
import hcmute.edu.vn.backend.dto.SignupRequest;
import hcmute.edu.vn.backend.entity.User;
import hcmute.edu.vn.backend.repository.UserRepository;
import hcmute.edu.vn.backend.security.JwtUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.test.util.ReflectionTestUtils;
import java.time.LocalDateTime;
import java.util.Optional;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * Mô-đun AUTH – kiểm thử đơn vị AuthService: đăng ký, đăng nhập, xác minh email, quên/đặt lại mật khẩu, Google.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AuthServiceTest {

    @Mock UserRepository userRepository;
    @Mock PasswordEncoder passwordEncoder;
    @Mock JwtUtils jwtUtils;
    @Mock JavaMailSender mailSender;
    @Mock VerificationCodeService verificationCodeService;
    @Mock DemoAccountPolicy demoAccountPolicy;

    @InjectMocks AuthService authService;

    // ------------------------------------------------------------------ Đăng ký / đăng nhập (đơn vị)

    private User stored(String email, String rawPassword, String status, boolean verified) {
        User u = new User();
        u.setId(1L);
        u.setEmail(email);
        u.setFullName("User A");
        u.setRole("ROLE_TRAVELLER");
        u.setStatus(status);
        u.setEmailVerified(verified);
        u.setPasswordHash("hash:" + rawPassword);
        when(userRepository.findByEmail(email)).thenReturn(Optional.of(u));
        return u;
    }

    private static LoginRequest login(String email, String password) {
        LoginRequest r = new LoginRequest();
        r.setEmail(email);
        r.setPassword(password);
        return r;
    }

    @org.junit.jupiter.api.BeforeEach
    void encoder() {
        when(passwordEncoder.encode(anyString())).thenAnswer(inv -> "hash:" + inv.getArgument(0));
        when(passwordEncoder.matches(anyString(), anyString()))
                .thenAnswer(inv -> ("hash:" + inv.getArgument(0)).equals(inv.getArgument(1)));
        when(jwtUtils.generateJwtTokenFromEmail(anyString())).thenReturn("jwt-token");
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
        ReflectionTestUtils.setField(authService, "frontendUrl", "http://localhost:5173/");
        useEmailPolicy(false);
    }

    /** Chính sách email thật (không tra DNS trong test); allowDemoSignup chỉ bật khi seed dữ liệu demo. */
    private void useEmailPolicy(boolean allowDemoSignup) {
        ReflectionTestUtils.setField(authService, "emailAddressPolicy", new EmailAddressPolicy(
                demoAccountPolicy, "", false, allowDemoSignup, domain -> EmailAddressPolicy.DnsVerdict.ACCEPTS_MAIL));
    }

    @Test
    @DisplayName("TC-AUTH-001/004 (đơn vị): Đăng ký hợp lệ băm mật khẩu, tự sinh username, gửi mã xác minh")
    void register_valid() throws Exception {
        when(userRepository.findByEmail(anyString())).thenReturn(Optional.empty());
        when(userRepository.existsByUsername(anyString())).thenReturn(false);
        SignupRequest req = new SignupRequest();
        req.setEmail(" a.b+1@test.com ");
        req.setPassword("Passw0rd!");
        req.setFullName("A B");

        authService.registerUser(req);

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(saved.capture());
        assertThat(saved.getValue().getEmail()).isEqualTo("a.b+1@test.com");
        assertThat(saved.getValue().getPasswordHash()).isEqualTo("hash:Passw0rd!").isNotEqualTo("Passw0rd!");
        assertThat(saved.getValue().getUsername()).isNotBlank();
        assertThat(saved.getValue().isEmailVerified()).isFalse();
        verify(verificationCodeService).sendCode(any(User.class), anyString(), isNull());
    }

    @Test
    @DisplayName("TC-AUTH-003/005/010 (đơn vị): Thiếu email, email đã xác minh, mật khẩu rỗng bị từ chối")
    void register_rejections() {
        stored("a@test.com", "Passw0rd!", "ACTIVE", true);
        SignupRequest empty = new SignupRequest();
        empty.setPassword("Passw0rd!");
        assertThatThrownBy(() -> authService.registerUser(empty)).hasMessage("Vui lòng nhập email");
        SignupRequest used = new SignupRequest();
        used.setEmail("a@test.com");
        used.setPassword("Passw0rd!");
        assertThatThrownBy(() -> authService.registerUser(used)).hasMessage("Email đã được sử dụng");
        SignupRequest noPassword = new SignupRequest();
        noPassword.setEmail("new@test.com");
        noPassword.setPassword("");
        assertThatThrownBy(() -> authService.registerUser(noPassword)).isInstanceOf(Exception.class);
        verify(userRepository, never()).save(any());
    }

    @Test
    @DisplayName("Đăng ký bằng email thử nghiệm @example.com bị từ chối (chỉ nhận email thật)")
    void register_demo_rejectedByDefault() {
        when(userRepository.findByEmail(anyString())).thenReturn(Optional.empty());
        when(demoAccountPolicy.isDemoEmail("demo@example.com")).thenReturn(true);
        SignupRequest req = new SignupRequest();
        req.setEmail("demo@example.com");
        req.setPassword("Passw0rd!");
        assertThatThrownBy(() -> authService.registerUser(req))
                .hasMessage("Vui lòng dùng email thật của bạn, không dùng email thử nghiệm");
        verify(userRepository, never()).save(any());
    }

    @Test
    @DisplayName("Khi bật ALLOW_DEMO_SIGNUP để seed dữ liệu: email demo được coi như đã xác minh, không gửi mã")
    void register_demo_allowedForSeeding() throws Exception {
        useEmailPolicy(true);
        when(userRepository.findByEmail(anyString())).thenReturn(Optional.empty());
        when(demoAccountPolicy.isDemoEmail("demo@example.com")).thenReturn(true);
        SignupRequest req = new SignupRequest();
        req.setEmail("demo@example.com");
        req.setPassword("Passw0rd!");
        authService.registerUser(req);
        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(saved.capture());
        assertThat(saved.getValue().isEmailVerified()).isTrue();
        verify(verificationCodeService, never()).sendCode(any(), anyString(), any());
    }

    @Test
    @DisplayName("TC-AUTH-016 (đơn vị): Đăng nhập đúng trả token, id, email, fullName, role")
    void login_ok() throws Exception {
        stored("a@test.com", "Passw0rd!", "ACTIVE", true);
        AuthResponse res = authService.authenticateUser(login("a@test.com", "Passw0rd!"));
        assertThat(res.getToken()).isEqualTo("jwt-token");
        assertThat(res.getEmail()).isEqualTo("a@test.com");
        assertThat(res.getRole()).isEqualTo("ROLE_TRAVELLER");
    }

    @Test
    @DisplayName("TC-AUTH-018/019/035 (đơn vị): Sai mật khẩu, email chưa đăng ký, mật khẩu rỗng → cùng một lỗi")
    void login_badCredentials() {
        stored("a@test.com", "Passw0rd!", "ACTIVE", true);
        when(userRepository.findByEmail("ghost@test.com")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> authService.authenticateUser(login("a@test.com", "Wrong123!")))
                .isInstanceOf(AuthService.BadCredentialsException.class);
        assertThatThrownBy(() -> authService.authenticateUser(login("ghost@test.com", "Passw0rd!")))
                .isInstanceOf(AuthService.BadCredentialsException.class);
        assertThatThrownBy(() -> authService.authenticateUser(login("a@test.com", null)))
                .isInstanceOf(AuthService.BadCredentialsException.class);
        verify(jwtUtils, never()).generateJwtTokenFromEmail(anyString());
    }

    @Test
    @DisplayName("TC-AUTH-021 (đơn vị): Tài khoản bị khóa / ngừng hoạt động không đăng nhập được")
    void login_locked() {
        User u = stored("a@test.com", "Passw0rd!", "LOCKED", true);
        u.setLockedReason("Spam");
        assertThatThrownBy(() -> authService.authenticateUser(login("a@test.com", "Passw0rd!")))
                .hasMessage("Tài khoản của bạn đã bị khóa. Lý do: Spam");
        u.setLockedReason(null);
        assertThatThrownBy(() -> authService.authenticateUser(login("a@test.com", "Passw0rd!")))
                .hasMessage("Tài khoản của bạn đã bị khóa");
        u.setStatus("DISABLED");
        assertThatThrownBy(() -> authService.authenticateUser(login("a@test.com", "Passw0rd!")))
                .hasMessage("Tài khoản của bạn đã ngừng hoạt động");
        u.setStatus("PENDING");
        assertThatThrownBy(() -> authService.authenticateUser(login("a@test.com", "Passw0rd!")))
                .hasMessage("Tài khoản hiện không hoạt động");
        verify(jwtUtils, never()).generateJwtTokenFromEmail(anyString());
    }

    @Test
    @DisplayName("TC-AUTH-038 (đơn vị): Chưa xác minh email → EmailNotVerifiedException, không có token; demo tự xác minh")
    void login_unverified() throws Exception {
        stored("a@test.com", "Passw0rd!", "ACTIVE", false);
        assertThatThrownBy(() -> authService.authenticateUser(login("a@test.com", "Passw0rd!")))
                .isInstanceOf(EmailNotVerifiedException.class);
        User demo = stored("demo@example.com", "Passw0rd!", "ACTIVE", false);
        when(demoAccountPolicy.isDemoEmail("demo@example.com")).thenReturn(true);
        assertThat(authService.authenticateUser(login("demo@example.com", "Passw0rd!")).getToken()).isEqualTo("jwt-token");
        assertThat(demo.isEmailVerified()).isTrue();
    }

    @Test
    @DisplayName("TC-AUTH-040/042 (đơn vị): Xác minh email; gửi lại mã cho email đã xác minh bị từ chối")
    void verifyAndResend() throws Exception {
        User u = stored("a@test.com", "Passw0rd!", "ACTIVE", false);
        authService.verifyEmail("a@test.com", "123456");
        assertThat(u.isEmailVerified()).isTrue();
        authService.verifyEmail("a@test.com", "123456");   // lần 2: idempotent
        verify(verificationCodeService, times(1)).consume(1L, "REGISTER", "123456");
        assertThatThrownBy(() -> authService.resendVerification("a@test.com"))
                .hasMessageStartingWith("Email này đã được xác minh");
        assertThatThrownBy(() -> authService.resendVerification(" "))
                .hasMessage("Vui lòng nhập email");
        assertThatThrownBy(() -> authService.resendVerification("ghost@test.com"))
                .hasMessage("Không tìm thấy tài khoản với email này");
        u.setEmailVerified(false);
        authService.resendVerification("a@test.com");
        verify(verificationCodeService).sendCode(u, "REGISTER", null);
    }

    @Test
    @DisplayName("TC-AUTH-043/044 (đơn vị): Quên mật khẩu tạo token 15 phút và gửi mail; email lạ bỏ qua im lặng")
    void forgotPassword() throws Exception {
        User u = stored("a@test.com", "Passw0rd!", "ACTIVE", true);
        authService.processForgotPassword(" a@test.com ");
        assertThat(u.getResetPasswordToken()).isNotBlank();
        assertThat(u.getTokenExpiryDate()).isAfter(LocalDateTime.now().plusMinutes(14));
        ArgumentCaptor<SimpleMailMessage> mail = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender).send(mail.capture());
        assertThat(mail.getValue().getText()).contains("http://localhost:5173/reset-password?token=" + u.getResetPasswordToken());

        when(userRepository.findByEmail("ghost@test.com")).thenReturn(Optional.empty());
        authService.processForgotPassword("ghost@test.com");
        authService.processForgotPassword(null);
        verify(mailSender, times(1)).send(any(SimpleMailMessage.class));
    }

    @Test
    @DisplayName("TC-AUTH-045/047 (đơn vị): Đặt lại mật khẩu: token sai, hết hạn, mật khẩu yếu, thành công")
    void resetPassword() throws Exception {
        User u = stored("a@test.com", "Passw0rd!", "ACTIVE", false);
        u.setResetPasswordToken("tok");
        when(userRepository.findByResetPasswordToken("tok")).thenReturn(Optional.of(u));
        when(userRepository.findByResetPasswordToken("bad")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.resetPassword("bad", "NewPassw0rd!"))
                .hasMessage("Token không hợp lệ hoặc không tồn tại");
        u.setTokenExpiryDate(LocalDateTime.now().minusSeconds(1));
        assertThatThrownBy(() -> authService.resetPassword("tok", "NewPassw0rd!"))
                .hasMessageStartingWith("Token đã hết hạn");
        u.setTokenExpiryDate(LocalDateTime.now().plusMinutes(1));
        assertThatThrownBy(() -> authService.resetPassword("tok", "short")).isInstanceOf(Exception.class);

        authService.resetPassword("tok", "NewPassw0rd!");
        assertThat(u.getPasswordHash()).isEqualTo("hash:NewPassw0rd!");
        assertThat(u.getResetPasswordToken()).isNull();
        assertThat(u.getPasswordChangedAt()).isNotNull();
        assertThat(u.isEmailVerified()).isTrue();
    }

    // ------------------------------------------------------------------ Đăng nhập Google (AC-AUTH-08)

    private static com.google.api.client.googleapis.auth.oauth2.GoogleIdToken.Payload googlePayload(
            String email, Boolean emailVerified) {
        var payload = new com.google.api.client.googleapis.auth.oauth2.GoogleIdToken.Payload();
        payload.setEmail(email);
        payload.setEmailVerified(emailVerified);
        payload.set("name", "Nguoi Dung Google");
        return payload;
    }

    @ParameterizedTest(name = "TC-AUTH-036 [{index}] email_verified = {0}")
    @org.junit.jupiter.params.provider.NullSource
    @ValueSource(booleans = {false})
    @DisplayName("TC-AUTH-036: Email Google chưa được Google xác minh → từ chối, không tạo tài khoản, không cấp token")
    void googleUnverifiedEmail_isRejected(Boolean emailVerified) throws Exception {
        AuthService spy = org.mockito.Mockito.spy(authService);
        org.mockito.Mockito.doReturn(googlePayload("victim@test.com", emailVerified))
                .when(spy).verifyGoogleToken("id-token");

        assertThatThrownBy(() -> spy.authenticateGoogleUser("id-token"))
                .hasMessage("Email của tài khoản Google này chưa được Google xác minh.");
        verify(userRepository, never()).findByEmail(anyString());
        verify(userRepository, never()).save(any());
        verify(jwtUtils, never()).generateJwtTokenFromEmail(anyString());
    }

    @Test
    @DisplayName("AC-AUTH-08 (ca P bổ sung cho TC-AUTH-036): Email Google đã xác minh, chưa có tài khoản → tạo tài khoản ACTIVE đã xác minh và cấp token")
    void googleVerifiedEmail_createsAccount() throws Exception {
        AuthService spy = org.mockito.Mockito.spy(authService);
        org.mockito.Mockito.doReturn(googlePayload("new.google@test.com", true))
                .when(spy).verifyGoogleToken("id-token");
        when(userRepository.findByEmail("new.google@test.com")).thenReturn(Optional.empty());
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
        when(passwordEncoder.encode(anyString())).thenReturn("hash");
        when(jwtUtils.generateJwtTokenFromEmail("new.google@test.com")).thenReturn("jwt");

        AuthResponse res = spy.authenticateGoogleUser("id-token");

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(saved.capture());
        assertThat(saved.getValue().isEmailVerified()).isTrue();
        assertThat(saved.getValue().getStatus()).isEqualTo("ACTIVE");
        assertThat(saved.getValue().getFullName()).isEqualTo("Nguoi Dung Google");
        assertThat(saved.getValue().getUsername()).isNotBlank();
        assertThat(res.getToken()).isEqualTo("jwt");
    }

    @Test
    @DisplayName("AC-AUTH-08 (ca N bổ sung): Đăng nhập Google vào tài khoản đang bị khóa → bị từ chối, không cấp token")
    void googleLockedAccount_isRejected() throws Exception {
        AuthService spy = org.mockito.Mockito.spy(authService);
        org.mockito.Mockito.doReturn(googlePayload("locked@test.com", true))
                .when(spy).verifyGoogleToken("id-token");
        User locked = stored("locked@test.com", "Passw0rd!", "LOCKED", true);
        when(userRepository.findByEmail("locked@test.com")).thenReturn(Optional.of(locked));

        assertThatThrownBy(() -> spy.authenticateGoogleUser("id-token")).isInstanceOf(Exception.class);
        verify(jwtUtils, never()).generateJwtTokenFromEmail(anyString());
    }
}
