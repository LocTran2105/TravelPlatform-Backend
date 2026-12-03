package hcmute.edu.vn.backend.controller;

import hcmute.edu.vn.backend.config.ApiErrors;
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
            return ResponseEntity.status(404).body(ApiErrors.safeMessage(e));
        }
    }

    // 1b. Đổi ảnh đại diện (ảnh JPG/PNG/WEBP/GIF/HEIC, tối đa 5MB)
    @PostMapping(value = "/avatar", consumes = "multipart/form-data")
    public ResponseEntity<?> uploadAvatar(@RequestParam("file") org.springframework.web.multipart.MultipartFile file) {
        try {
            String url = userService.updateAvatar(getCurrentUserEmail(), file);
            return ResponseEntity.ok(java.util.Map.of("avatar", url));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(ApiErrors.safeMessage(e));
        }
    }

    // 1c. Gỡ ảnh đại diện (quay về chữ cái đầu tên)
    @DeleteMapping("/avatar")
    public ResponseEntity<?> removeAvatar() {
        try {
            userService.updateAvatar(getCurrentUserEmail(), null);
            return ResponseEntity.noContent().build();
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(ApiErrors.safeMessage(e));
        }
    }

    // 2. Cập nhật thông tin cá nhân
    @PutMapping("/profile")
    public ResponseEntity<?> updateProfile(@RequestBody UpdateProfileRequest request) {
        try {
            String email = getCurrentUserEmail();
            userService.updateProfile(email, request);
            return ResponseEntity.ok("Cập nhật thông tin thành công");
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(ApiErrors.safeMessage(e));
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
            return ResponseEntity.badRequest().body(ApiErrors.safeMessage(e));
        }
    }

    /** Gửi lại mã cho yêu cầu đổi mật khẩu đang chờ. */
    @PostMapping("/change-password/resend")
    public ResponseEntity<?> resendPasswordChangeCode() {
        try {
            return ResponseEntity.ok(userService.resendPasswordChangeCode(getCurrentUserEmail()));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(ApiErrors.safeMessage(e));
        }
    }

    /** Bước 2: { code } -> đúng mã thì đổi mật khẩu. */
    @PostMapping("/change-password/confirm")
    public ResponseEntity<?> confirmPasswordChange(@RequestBody CodeRequest request) {
        try {
            String token = userService.confirmPasswordChange(getCurrentUserEmail(), request.code());
            return ResponseEntity.ok(java.util.Map.of("message", "Đổi mật khẩu thành công", "token", token));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(ApiErrors.safeMessage(e));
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
            return ResponseEntity.status(404).body(ApiErrors.safeMessage(e));
        }
    }
}