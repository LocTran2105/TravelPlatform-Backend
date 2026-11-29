package hcmute.edu.vn.backend.controller;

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
import hcmute.edu.vn.backend.security.JwtUtils;
import hcmute.edu.vn.backend.service.AuthService;
import hcmute.edu.vn.backend.service.EmailNotVerifiedException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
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

    /** Tạo tài khoản chưa xác minh và gửi mã 6 số về email; trả về { message, email, expiresInMinutes, resendAfterSeconds }. */
    @PostMapping("/register")
    public ResponseEntity<?> registerUser(@RequestBody SignupRequest signUpRequest) {
        try {
            return ResponseEntity.ok(authService.registerUser(signUpRequest));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body("Lỗi: " + e.getMessage());
        }
    }

    /** Nhập mã xác minh email: { email, code }. */
    @PostMapping("/verify-email")
    public ResponseEntity<?> verifyEmail(@RequestBody VerifyEmailRequest request) {
        try {
            authService.verifyEmail(request.email(), request.code());
            return ResponseEntity.ok("Xác minh email thành công! Bạn có thể đăng nhập.");
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    /** Gửi lại mã xác minh email: { email }. */
    @PostMapping("/resend-verification")
    public ResponseEntity<?> resendVerification(@RequestBody EmailRequest request) {
        try {
            return ResponseEntity.ok(authService.resendVerification(request.email()));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    @PostMapping("/login")
    public ResponseEntity<?> authenticateUser(@RequestBody LoginRequest loginRequest) {
        try {
            // Service trả về đối tượng AuthResponse, Controller chỉ việc ném nó vào ResponseEntity
            return ResponseEntity.ok(authService.authenticateUser(loginRequest));
        } catch (EmailNotVerifiedException e) {
            // Frontend nhận code này để chuyển sang trang nhập mã xác minh
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of(
                    "code", EmailNotVerifiedException.CODE,
                    "message", e.getMessage(),
                    "email", e.getEmail()));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body("Lỗi: " + e.getMessage());
        }
    }

    // Nơi tiếp nhận Request từ ReactJS và đẩy qua Service xử lý
    @PostMapping("/google")
    public ResponseEntity<?> authenticateGoogleUser(@RequestBody GoogleLoginRequest request) {
        try {
            return ResponseEntity.ok(authService.authenticateGoogleUser(request.getToken()));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body("Lỗi xác thực: " + e.getMessage());
        }
    }

    @PostMapping("/forgot-password")
    public ResponseEntity<?> forgotPassword(@RequestParam String email) {
        try {
            authService.processForgotPassword(email);
            return ResponseEntity.ok("Đã gửi email hướng dẫn khôi phục mật khẩu!");
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    @PostMapping("/reset-password")
    public ResponseEntity<?> resetPassword(@RequestParam String token, @RequestBody java.util.Map<String, String> request) {
        try {
            String newPassword = request.get("newPassword");
            authService.resetPassword(token, newPassword);
            return ResponseEntity.ok("Đặt lại mật khẩu thành công!");
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }
}