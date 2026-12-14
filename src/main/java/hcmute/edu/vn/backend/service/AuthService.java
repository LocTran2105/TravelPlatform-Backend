package hcmute.edu.vn.backend.service;

import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier;
import com.google.api.client.http.javanet.NetHttpTransport;
import com.google.api.client.json.gson.GsonFactory;
import hcmute.edu.vn.backend.dto.AuthResponse;
import hcmute.edu.vn.backend.dto.EmailVerificationDtos.CodeSentResponse;
import hcmute.edu.vn.backend.dto.LoginRequest;
import hcmute.edu.vn.backend.dto.SignupRequest;
import hcmute.edu.vn.backend.entity.EmailVerificationCode;
import hcmute.edu.vn.backend.entity.User;
import hcmute.edu.vn.backend.repository.UserRepository;
import hcmute.edu.vn.backend.security.JwtUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.Optional;
import java.util.UUID;

@Service // Đánh dấu đây là tầng Service
public class AuthService {

    /** Sai email hoặc mật khẩu (controller dùng để đếm số lần đăng nhập sai). */
    public static class BadCredentialsException extends Exception {
        public BadCredentialsException() {
            super(BAD_CREDENTIALS);
        }
    }

    private static final int SAVE_ATTEMPTS = 5;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtUtils jwtUtils;

    @Value("${google.client.id}")
    private String googleClientId;

    @Value("${app.frontend-url:http://localhost:5173}")
    private String frontendUrl;

    /** Một câu chung cho mọi lần đăng nhập sai: không cho người lạ dò email nào đã đăng ký. */
    public static final String BAD_CREDENTIALS = "Email hoặc mật khẩu không chính xác";

    @Autowired
    private JavaMailSender mailSender;

    @Autowired
    private VerificationCodeService verificationCodeService;

    @Autowired
    private DemoAccountPolicy demoAccountPolicy;

    @Autowired
    private EmailAddressPolicy emailAddressPolicy;

    /**
     * Logic Đăng ký: tạo tài khoản CHƯA xác minh và gửi mã 6 số về email.
     * Email đã có tài khoản nhưng chưa xác minh (vd. người khác gõ nhầm email của bạn, hoặc bạn đăng ký
     * lại vì không nhận được mã) thì cho đăng ký lại: cập nhật thông tin và gửi mã mới.
     */
    public CodeSentResponse registerUser(SignupRequest signUpRequest) throws Exception {
        String email = EmailAddressPolicy.normalize(signUpRequest.getEmail());
        // Chỉ nhận email nhận được thư thật: chặn email thử nghiệm (example.com...), hộp thư dùng một lần,
        // tên miền gõ nhầm hoặc không tồn tại. Tài khoản đã đăng ký trước đó không bị ảnh hưởng.
        emailAddressPolicy.requireDeliverable(email);
        PasswordPolicy.requireValid(signUpRequest.getPassword());

        User existing = userRepository.findByEmail(email).orElse(null);
        if (existing != null && existing.isEmailVerified()) {
            throw new Exception("Email đã được sử dụng");
        }
        String phone = signUpRequest.getPhoneNumber();
        if (phone != null && userRepository.findByPhoneNumber(phone)
                .filter(owner -> existing == null || !owner.getId().equals(existing.getId()))
                .isPresent()) {
            throw new Exception("Số điện thoại đã được sử dụng");
        }

        User user = existing != null ? existing : new User();
        user.setEmail(email);
        user.setPhoneNumber(phone);
        user.setFullName(signUpRequest.getFullName());
        user.setPasswordHash(passwordEncoder.encode(signUpRequest.getPassword()));
        user.setRole("ROLE_TRAVELLER");
        user.setStatus("ACTIVE");
        // Mọi tài khoản mới phải nhập mã OTP gửi về email. Ngoại lệ duy nhất: seed dữ liệu demo trên máy dev
        // (ALLOW_DEMO_SIGNUP=true, mặc định tắt) vì tên miền demo không có hộp thư thật.
        boolean demo = emailAddressPolicy.isAllowedDemoSignup(email);
        user.setEmailVerified(demo);

        // Username tự tạo từ email (đăng ký thường và đăng nhập Google dùng chung một hàm)
        user = existing != null ? userRepository.save(user) : saveWithUniqueUsername(user);

        if (demo) {
            return CodeSentResponse.noVerificationNeeded(email);
        }
        return verificationCodeService.sendCode(user, EmailVerificationCode.REGISTER, null);
    }

    /** Nhập mã xác minh email. Đúng mã thì tài khoản được kích hoạt (đăng nhập được). */
    @Transactional
    public void verifyEmail(String email, String code) throws Exception {
        User user = findByEmailOrThrow(email);
        if (user.isEmailVerified()) {
            return; // đã xác minh trước đó (vd. bấm xác nhận hai lần): coi như thành công
        }
        verificationCodeService.consume(user.getId(), EmailVerificationCode.REGISTER, code);
        user.setEmailVerified(true);
        userRepository.save(user);
    }

    /** Gửi lại mã xác minh email (giới hạn 1 lần mỗi 60 giây). */
    public CodeSentResponse resendVerification(String email) throws Exception {
        User user = findByEmailOrThrow(email);
        if (user.isEmailVerified()) {
            throw new Exception("Email này đã được xác minh. Bạn có thể đăng nhập ngay.");
        }
        return verificationCodeService.sendCode(user, EmailVerificationCode.REGISTER, null);
    }

    // Logic Đăng nhập
    public AuthResponse authenticateUser(LoginRequest loginRequest) throws Exception {
        Optional<User> userOptional = userRepository.findByEmail(loginRequest.getEmail());

        if (userOptional.isEmpty()) {
            throw new BadCredentialsException();
        }

        User user = userOptional.get();

        if (loginRequest.getPassword() == null
                || !passwordEncoder.matches(loginRequest.getPassword(), user.getPasswordHash())) {
            throw new BadCredentialsException();
        }

        assertAccountUsable(user);

        // Tài khoản demo đã có sẵn (partner seed @example.com, tạo trước khi bắt buộc email thật): giữ đăng nhập được
        if (!user.isEmailVerified() && demoAccountPolicy.isDemoEmail(user.getEmail())) {
            user.setEmailVerified(true);
            user = userRepository.save(user);
        }

        // Kiểm tra sau mật khẩu: chỉ người biết mật khẩu mới biết tài khoản đang chờ xác minh
        if (!user.isEmailVerified()) {
            throw new EmailNotVerifiedException(user.getEmail());
        }

        String jwtToken = jwtUtils.generateJwtTokenFromEmail(user.getEmail());

        return new AuthResponse(
                jwtToken,
                user.getId(),
                user.getEmail(),
                user.getFullName(),
                user.getRole()
        );
    }

    // Logic Đăng nhập bằng Google
    public AuthResponse authenticateGoogleUser(String token) throws Exception {
        GoogleIdToken.Payload payload = verifyGoogleToken(token);
        String email = payload.getEmail();
        // Chỉ tin email Google đã xác minh: nếu không, người khác có thể gắn email của bạn vào tài khoản Google
        // của họ rồi đăng nhập vào tài khoản của bạn ở đây.
        if (email == null || email.isBlank() || !Boolean.TRUE.equals(payload.getEmailVerified())) {
            throw new Exception("Email của tài khoản Google này chưa được Google xác minh.");
        }
        String name = (String) payload.get("name");

        User user = userRepository.findByEmail(email).orElse(null);

        if (user == null) {
            user = new User();
            user.setEmail(email);
            // full_name NOT NULL: Google không trả tên thì lấy phần trước @ của email
            user.setFullName(name != null && !name.isBlank() ? name.trim() : email.split("@")[0]);
            user.setRole("ROLE_TRAVELLER");
            user.setStatus("ACTIVE");
            user.setEmailVerified(true); // Google đã xác minh email này
            user.setPasswordHash(passwordEncoder.encode(java.util.UUID.randomUUID().toString()));
            // Số điện thoại để trống (cột cho phép NULL); người dùng tự bổ sung trong hồ sơ nếu cần
            // username NOT NULL: lấy từ email Google (trước đây thiếu nên không tạo được tài khoản mới)
            user = saveWithUniqueUsername(user);
        } else {
            // Tài khoản đã có: Google cũng phải tuân thủ trạng thái khóa / ngừng hoạt động
            assertAccountUsable(user);
            // Đăng ký thường nhưng chưa nhập mã: đăng nhập Google chứng minh được quyền sở hữu email
            if (!user.isEmailVerified()) {
                user.setEmailVerified(true);
                user = userRepository.save(user);
            }
        }

        String jwt = jwtUtils.generateJwtTokenFromEmail(user.getEmail());

        // Trả về đủ 5 tham số (có thêm fullName) để không bị lỗi Expected 5 arguments
        return new AuthResponse(jwt, user.getId(), user.getEmail(), user.getFullName(), user.getRole());
    }

    // Xác minh chữ ký và audience của ID token với Google; tách riêng để kiểm thử giả lập được payload.
    GoogleIdToken.Payload verifyGoogleToken(String token) throws Exception {
        GoogleIdTokenVerifier verifier = new GoogleIdTokenVerifier.Builder(new NetHttpTransport(), new GsonFactory())
                .setAudience(Collections.singletonList(googleClientId))
                .build();

        GoogleIdToken idToken = verifier.verify(token);
        if (idToken == null) {
            throw new Exception("Token Google không hợp lệ");
        }
        return idToken.getPayload();
    }

    // 1. Logic Gửi Email Quên Mật Khẩu
    // Email không tồn tại thì lặng lẽ bỏ qua: controller luôn trả cùng một câu trả lời.
    public void processForgotPassword(String email) throws Exception {
        Optional<User> userOpt = email == null ? Optional.empty() : userRepository.findByEmail(email.trim());
        if (userOpt.isEmpty()) {
            return;
        }

        User user = userOpt.get();
        // Tạo token ngẫu nhiên và thời gian hết hạn (VD: 15 phút)
        String token = UUID.randomUUID().toString();
        user.setResetPasswordToken(token);
        user.setTokenExpiryDate(LocalDateTime.now().plusMinutes(15));
        userRepository.save(user);

        // Gửi email
        String resetLink = frontendUrl.replaceAll("/+$", "") + "/reset-password?token=" + token; // Link trỏ về ReactJS
        SimpleMailMessage message = new SimpleMailMessage();
        message.setTo(user.getEmail());
        message.setSubject("[TravelPlatform] Yêu cầu khôi phục mật khẩu");
        message.setText("Chào " + user.getFullName() + ",\n\n"
                + "Bạn đã yêu cầu đặt lại mật khẩu. Vui lòng click vào link dưới đây để tiến hành:\n"
                + resetLink + "\n\n"
                + "Link này sẽ hết hạn trong 15 phút.\n"
                + "Nếu bạn không yêu cầu, vui lòng bỏ qua email này.");

        mailSender.send(message);
    }

    // 2. Logic Đặt Lại Mật Khẩu
    public void resetPassword(String token, String newPassword) throws Exception {
        Optional<User> userOpt = userRepository.findByResetPasswordToken(token);

        if (userOpt.isEmpty()) {
            throw new Exception("Token không hợp lệ hoặc không tồn tại");
        }

        PasswordPolicy.requireValid(newPassword);

        User user = userOpt.get();
        if (user.getTokenExpiryDate() == null || user.getTokenExpiryDate().isBefore(LocalDateTime.now())) {
            throw new Exception("Token đã hết hạn. Vui lòng yêu cầu lại");
        }

        // Cập nhật mật khẩu mới và xóa token
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        user.setPasswordChangedAt(LocalDateTime.now());
        user.setResetPasswordToken(null);
        user.setTokenExpiryDate(null);
        // Mở được link trong email = sở hữu email này
        user.setEmailVerified(true);
        userRepository.save(user);
    }

    // ------------------------------------------------------------------
    // HỖ TRỢ
    // ------------------------------------------------------------------

    private User findByEmailOrThrow(String email) throws Exception {
        String normalized = email == null ? "" : email.trim();
        if (normalized.isEmpty()) {
            throw new Exception("Vui lòng nhập email");
        }
        return userRepository.findByEmail(normalized)
                .orElseThrow(() -> new Exception("Không tìm thấy tài khoản với email này"));
    }

    /** Chỉ tài khoản ACTIVE mới được đăng nhập (khớp với AuthTokenFilter). */
    private void assertAccountUsable(User user) throws Exception {
        String status = user.getStatus();
        if ("ACTIVE".equalsIgnoreCase(status)) {
            return;
        }
        if ("LOCKED".equalsIgnoreCase(status)) {
            String reason = user.getLockedReason();
            throw new Exception(reason == null || reason.isBlank()
                    ? "Tài khoản của bạn đã bị khóa"
                    : "Tài khoản của bạn đã bị khóa. Lý do: " + reason);
        }
        if ("DISABLED".equalsIgnoreCase(status)) {
            throw new Exception("Tài khoản của bạn đã ngừng hoạt động");
        }
        throw new Exception("Tài khoản hiện không hoạt động");
    }

    /**
     * Lưu user mới kèm username tạo từ email. Nếu hai người đăng ký cùng lúc và trùng username
     * (UNIQUE chặn ở DB) thì chọn lại username khác rồi thử tiếp.
     */
    private User saveWithUniqueUsername(User user) throws Exception {
        for (int attempt = 0; attempt < SAVE_ATTEMPTS; attempt++) {
            String username = UsernameGenerator.unique(user.getEmail(), userRepository::existsByUsername);
            if (username == null) {
                throw new Exception("Không thể tạo tên người dùng, vui lòng thử lại");
            }
            user.setUsername(username);
            try {
                return userRepository.save(user);
            } catch (DataIntegrityViolationException e) {
                if (userRepository.existsByEmail(user.getEmail())) {
                    throw new Exception("Email đã được sử dụng");
                }
                // còn lại: trùng username do đăng ký đồng thời -> vòng sau chọn lại
            }
        }
        throw new Exception("Không thể tạo tên người dùng, vui lòng thử lại");
    }
}
