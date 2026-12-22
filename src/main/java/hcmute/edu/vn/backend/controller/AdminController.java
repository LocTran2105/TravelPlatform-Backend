package hcmute.edu.vn.backend.controller;

import hcmute.edu.vn.backend.config.ApiErrors;
import hcmute.edu.vn.backend.service.AdminService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminController {

    private final AdminService adminService;

    // API: Phê duyệt cảnh báo trên bản đồ
    @PutMapping("/alerts/{alertId}/approve")
    public ResponseEntity<?> approveAlert(@PathVariable Long alertId, @RequestParam boolean isApproved) {
        try {
            return ResponseEntity.ok(adminService.processAlert(alertId, isApproved));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body("Lỗi: " + ApiErrors.safeMessage(e));
        }
    }

    // Báo cáo vi phạm: xử lý qua /api/moderation (ModerationController); bỏ API cũ đọc bảng reports.
}
