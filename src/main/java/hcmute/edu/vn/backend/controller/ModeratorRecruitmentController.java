package hcmute.edu.vn.backend.controller;

import hcmute.edu.vn.backend.config.ApiErrors;
import hcmute.edu.vn.backend.dto.ModeratorRecruitmentDtos.ApplyRequest;
import hcmute.edu.vn.backend.service.ModeratorApplicationService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;
import java.util.NoSuchElementException;
import java.util.function.Supplier;

/**
 * Người dùng xem bài tuyển kiểm duyệt viên và nộp đơn.
 * GET mở cho khách (SecurityConfig); nộp / rút đơn cần đăng nhập.
 */
@RestController
@RequestMapping("/api/moderator-recruitments")
@RequiredArgsConstructor
public class ModeratorRecruitmentController {

    private final ModeratorApplicationService service;

    @GetMapping
    public ResponseEntity<?> list() {
        return run(service::listPublic);
    }

    /** Bài ưu tiên cho banner; 204 khi không có. */
    @GetMapping("/featured")
    public ResponseEntity<?> featured() {
        try {
            return service.featured()
                    .<ResponseEntity<?>>map(ResponseEntity::ok)
                    .orElseGet(() -> ResponseEntity.noContent().build());
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body("Lỗi tải bài tuyển: " + ApiErrors.safeMessage(e));
        }
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> detail(@PathVariable Long id, Principal principal) {
        return run(() -> service.detail(id, principal != null ? principal.getName() : null));
    }

    @PostMapping("/{id}/applications")
    public ResponseEntity<?> apply(@PathVariable Long id, @RequestBody(required = false) ApplyRequest body,
                                   Principal principal) {
        return run(() -> service.apply(principal.getName(), id, body));
    }

    @DeleteMapping("/{id}/applications/me")
    public ResponseEntity<?> withdraw(@PathVariable Long id, Principal principal) {
        return run(() -> service.withdraw(principal.getName(), id));
    }

    // ------------------------------------------------------------------

    private ResponseEntity<?> run(Supplier<Object> action) {
        try {
            return ResponseEntity.ok(action.get());
        } catch (NoSuchElementException e) {
            return ResponseEntity.status(404).body(ApiErrors.safeMessage(e));
        } catch (AccessDeniedException e) {
            return ResponseEntity.status(403).body(ApiErrors.safeMessage(e));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(ApiErrors.safeMessage(e));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(409).body(ApiErrors.safeMessage(e));
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body("Lỗi tuyển kiểm duyệt viên: " + ApiErrors.safeMessage(e));
        }
    }
}
