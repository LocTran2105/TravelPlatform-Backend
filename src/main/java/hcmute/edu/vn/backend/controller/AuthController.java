package hcmute.edu.vn.backend.controller;

import hcmute.edu.vn.backend.config.ApiErrors;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier;
import com.google.api.client.http.javanet.NetHttpTransport;
import com.google.api.client.json.gson.GsonFactory;
import hcmute.edu.vn.backend.dto.AuthResponse;
import hcmute.edu.vn.backend.dto.EmailVerificationDtos.EmailRequest;
import hcmute.edu.vn.backend.dto.EmailVerificationDtos.VerifyEmailRequest;
import hcmute.edu.vn.backend.dto.GoogleLoginRequest;
import hcmute.edu.vn.backend.dto.LoginRequest;
import hcmute.edu.vn.backend.dto.SignupRequest;
import hcmute.edu.vn.backend.entity.User;
import hcmute.edu.vn.backend.repository.UserRepository;
import hcmute.edu.vn.backend.security.AuthRateLimiter;
import hcmute.edu.vn.backend.security.AuthRateLimiter.LimitExceededException;
import hcmute.edu.vn.backend.security.AuthRateLimiter.Rule;
import hcmute.edu.vn.backend.security.JwtUtils;
import hcmute.edu.vn.backend.service.AuthService;
import hcmute.edu.vn.backend.service.EmailNotVerifiedException;
import hcmute.edu.vn.backend.service.VerificationCodeService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;
import java.util.Collections;
import java.util.Map;


@RestController
@RequestMapping("/api/auth")
public class AuthController {

    @Value("${google.client.id}")
    private String googleClientId;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtUtils jwtUtils;
    @Autowired
    private AuthService authService; // Chỉ tiêm Service vào Controller

    @Autowired
    private VerificationCodeService verificationCodeService;

    @Autowired
    private AuthRateLimiter rateLimiter;

    /** Gọi quá nhiều lần: 429 + Retry-After, body là câu thông báo (frontend hiển thị trực tiếp). */
    private static ResponseEntity<String> tooMany(LimitExceededException e) {
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .header(HttpHeaders.RETRY_AFTER, String.valueOf(e.getRetryAfterSeconds()))
                .body(ApiErrors.safeMessage(e));
    }

    /** Tạo tài khoản chưa xác minh và gửi mã 6 số về email; trả về { message, email, expiresInMinutes, resendAfterSeconds }. */
    @PostMapping("/register")
    public ResponseEntity<?> registerUser(@RequestBody SignupRequest signUpRequest, HttpServletRequest http) {
        try {
            rateLimiter.acquire(Rule.REGISTER_IP, http.getRemoteAddr());
            return ResponseEntity.ok(authService.registerUser(signUpRequest));
        } catch (LimitExceededException e) {
            return tooMany(e);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body("Lỗi: " + ApiErrors.safeMessage(e));
        }
    }

    /** Nhập mã xác minh email: { email, code }. */
    @PostMapping("/verify-email")
    public ResponseEntity<?> verifyEmail(@RequestBody VerifyEmailRequest request) {
        try {
            authService.verifyEmail(request.email(), request.code());
            return ResponseEntity.ok("Xác minh email thành công! Bạn có thể đăng nhập.");
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(ApiErrors.safeMessage(e));
        }
    }

    /** Gửi lại mã xác minh email: { email }. */
    @PostMapping("/resend-verification")
    public ResponseEntity<?> resendVerification(@RequestBody EmailRequest request) {
        try {
            return ResponseEntity.ok(authService.resendVerification(request.email()));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(ApiErrors.safeMessage(e));
        }
    }

    /** Email chứa mã (đăng ký / đổi mật khẩu) đã gửi đi chưa; id ngẫu nhiên lấy từ deliveryId lúc yêu cầu mã. */
    @GetMapping("/code-delivery/{id}")
    public ResponseEntity<?> codeDelivery(@PathVariable String id) {
        return ResponseEntity.ok(verificationCodeService.deliveryStatus(id));
    }

    @PostMapping("/login")
    public ResponseEntity<?> authenticateUser(@RequestBody LoginRequest loginRequest, HttpServletRequest http) {
        String email = loginRequest.getEmail();
        String ip = http.getRemoteAddr();
        try {
            // Chỉ đếm lần đăng nhập SAI: người gõ đúng không bao giờ bị chặn oan
            rateLimiter.check(Rule.LOGIN_EMAIL, email);
            rateLimiter.check(Rule.LOGIN_IP, ip);
            // Service trả về đối tượng AuthResponse, Controller chỉ việc ném nó vào ResponseEntity
            AuthResponse response = authService.authenticateUser(loginRequest);
            rateLimiter.reset(Rule.LOGIN_EMAIL, email);
            return ResponseEntity.ok(response);
        } catch (EmailNotVerifiedException e) {
            // Mật khẩu đúng nhưng chưa xác minh: không tính là đăng nhập sai
            // Frontend nhận code này để chuyển sang trang nhập mã xác minh
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of(
                    "code", EmailNotVerifiedException.CODE,
                    "message", ApiErrors.safeMessage(e),
                    "email", e.getEmail()));
        } catch (LimitExceededException e) {
            return tooMany(e);
        } catch (AuthService.BadCredentialsException e) {
            rateLimiter.record(Rule.LOGIN_EMAIL, email);
            rateLimiter.record(Rule.LOGIN_IP, ip);
            return ResponseEntity.badRequest().body("Lỗi: " + ApiErrors.safeMessage(e));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body("Lỗi: " + ApiErrors.safeMessage(e));
        }
    }

    // Nơi tiếp nhận Request từ ReactJS và đẩy qua Service xử lý
    @PostMapping("/google")
    public ResponseEntity<?> authenticateGoogleUser(@RequestBody GoogleLoginRequest request) {
        try {
            return ResponseEntity.ok(authService.authenticateGoogleUser(request.getToken()));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body("Lỗi xác thực: " + ApiErrors.safeMessage(e));
        }
    }

    @PostMapping("/forgot-password")
    public ResponseEntity<?> forgotPassword(@RequestParam String email, HttpServletRequest http) {
        try {
            rateLimiter.acquire(Rule.FORGOT_IP, http.getRemoteAddr());
            rateLimiter.acquire(Rule.FORGOT_EMAIL, email);
            authService.processForgotPassword(email);
            // Cùng một câu dù email có tồn tại hay không (không cho dò tài khoản)
            return ResponseEntity.ok("Nếu email đã đăng ký, hướng dẫn khôi phục mật khẩu đã được gửi tới hộp thư.");
        } catch (LimitExceededException e) {
            return tooMany(e);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body("Không gửi được email lúc này. Vui lòng thử lại sau.");
        }
    }

    @PostMapping("/reset-password")
    public ResponseEntity<?> resetPassword(@RequestParam String token, @RequestBody java.util.Map<String, String> request) {
        try {
            String newPassword = request.get("newPassword");
            authService.resetPassword(token, newPassword);
            return ResponseEntity.ok("Đặt lại mật khẩu thành công");
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(ApiErrors.safeMessage(e));
        }
    }
}