package hcmute.edu.vn.backend.controller;

import hcmute.edu.vn.backend.config.ApiErrors;
import hcmute.edu.vn.backend.dto.AdminUserStatusRequest;
import hcmute.edu.vn.backend.service.AdminUserService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;

/**
 * Admin > Người dùng. Chỉ ROLE_ADMIN (SecurityConfig chặn /api/admin/**).
 * Lỗi IllegalArgument / IllegalState / NoSuchElement được GlobalExceptionHandler đổi thành 400 / 500 / 404.
 */
@RestController
@RequestMapping("/api/admin/users")
@RequiredArgsConstructor
public class AdminUserController {

    private final AdminUserService userService;

    /** Danh sách: lọc role, status, verified (true/false), tìm theo tên / email / username / SĐT. */
    @GetMapping
    public ResponseEntity<?> getUsers(
            @RequestParam(required = false) String role,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Boolean verified,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return ResponseEntity.ok(userService.getUsers(role, status, verified, keyword, page, size));
    }

    /** Số đếm ở đầu trang. */
    @GetMapping("/summary")
    public ResponseEntity<?> getSummary() {
        return ResponseEntity.ok(userService.getSummary());
    }

    /** Chi tiết: hoạt động, đơn đã nộp, lịch sử thao tác của admin. */
    @GetMapping("/{userId}")
    public ResponseEntity<?> getDetail(@PathVariable Long userId) {
        return ResponseEntity.ok(userService.getDetail(userId));
    }

    /** Khóa ({status: LOCKED, reason}) hoặc mở khóa ({status: ACTIVE}). */
    @PatchMapping("/{userId}/status")
    public ResponseEntity<?> updateStatus(@PathVariable Long userId,
                                          @RequestBody AdminUserStatusRequest request,
                                          Principal principal) {
        try {
            return ResponseEntity.ok(userService.updateStatus(userId, request, principal.getName()));
        } catch (IllegalArgumentException | IllegalStateException exception) {
            return ResponseEntity.badRequest().body(ApiErrors.safeMessage(exception));
        }
    }

    /** Xác minh email thủ công. */
    @PostMapping("/{userId}/verify-email")
    public ResponseEntity<?> verifyEmail(@PathVariable Long userId, Principal principal) {
        try {
            return ResponseEntity.ok(userService.verifyEmail(userId, principal.getName()));
        } catch (IllegalArgumentException | IllegalStateException exception) {
            return ResponseEntity.badRequest().body(ApiErrors.safeMessage(exception));
        }
    }
}
