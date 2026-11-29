package hcmute.edu.vn.backend.controller;

import hcmute.edu.vn.backend.dto.EmailVerificationDtos.ChangePasswordRequest;
import hcmute.edu.vn.backend.dto.EmailVerificationDtos.CodeRequest;
import hcmute.edu.vn.backend.dto.UpdateProfileRequest;
import hcmute.edu.vn.backend.dto.UserMinimalDTO;
import hcmute.edu.vn.backend.dto.UserProfileDTO;
import hcmute.edu.vn.backend.service.UserService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/users")
public class UserController {

    @Autowired
    private UserService userService;

    private String getCurrentUserEmail() {
        return SecurityContextHolder.getContext().getAuthentication().getName();
    }

    // 1. Lấy thông tin cá nhân
    @GetMapping("/profile")
    public ResponseEntity<?> getProfile() {
        try {
            String email = getCurrentUserEmail();
            UserProfileDTO profile = userService.getUserProfile(email);
            return ResponseEntity.ok(profile);
        } catch (Exception e) {
            return ResponseEntity.status(404).body(e.getMessage());
        }
    }

    // 2. Cập nhật thông tin cá nhân
    @PutMapping("/profile")
    public ResponseEntity<?> updateProfile(@RequestBody UpdateProfileRequest request) {
        try {
            String email = getCurrentUserEmail();
            userService.updateProfile(email, request);
            return ResponseEntity.ok("Cập nhật thông tin thành công!");
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    // 3. Đổi mật khẩu: xác nhận bằng mã gửi về email (không còn đổi thẳng bằng PUT /change-password)

    /** Bước 1: { oldPassword, newPassword } -> gửi mã 6 số về email. */
    @PostMapping("/change-password/request")
    public ResponseEntity<?> requestPasswordChange(@RequestBody ChangePasswordRequest request) {
        try {
            return ResponseEntity.ok(userService.requestPasswordChange(
                    getCurrentUserEmail(), request.oldPassword(), request.newPassword()));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    /** Gửi lại mã cho yêu cầu đổi mật khẩu đang chờ. */
    @PostMapping("/change-password/resend")
    public ResponseEntity<?> resendPasswordChangeCode() {
        try {
            return ResponseEntity.ok(userService.resendPasswordChangeCode(getCurrentUserEmail()));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    /** Bước 2: { code } -> đúng mã thì đổi mật khẩu. */
    @PostMapping("/change-password/confirm")
    public ResponseEntity<?> confirmPasswordChange(@RequestBody CodeRequest request) {
        try {
            userService.confirmPasswordChange(getCurrentUserEmail(), request.code());
            return ResponseEntity.ok("Đổi mật khẩu thành công!");
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        }
    }

    //4. Trang profile
    @GetMapping("/{username}")
    public ResponseEntity<?> getPublicProfile(@PathVariable String username, java.security.Principal principal) {
        try {
            // Lấy email của người đang thao tác (nếu có đăng nhập)
            String currentUserEmail = (principal != null) ? principal.getName() : null;

            // Truyền email xuống Service để check Follow
            UserMinimalDTO publicProfile = userService.getPublicProfile(username, currentUserEmail);
            return ResponseEntity.ok(publicProfile);
        } catch (Exception e) {
            return ResponseEntity.status(404).body(e.getMessage());
        }
    }
}