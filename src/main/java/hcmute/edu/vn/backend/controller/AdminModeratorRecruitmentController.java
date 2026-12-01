package hcmute.edu.vn.backend.controller;

import hcmute.edu.vn.backend.config.ApiErrors;
import hcmute.edu.vn.backend.dto.ModeratorRecruitmentDtos.ApproveRequest;
import hcmute.edu.vn.backend.dto.ModeratorRecruitmentDtos.FeaturedRequest;
import hcmute.edu.vn.backend.dto.ModeratorRecruitmentDtos.RecruitmentRequest;
import hcmute.edu.vn.backend.dto.ModeratorRecruitmentDtos.RejectRequest;
import hcmute.edu.vn.backend.dto.ModeratorRecruitmentDtos.StatusRequest;
import hcmute.edu.vn.backend.service.ModeratorRecruitmentService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;
import java.util.NoSuchElementException;
import java.util.function.Supplier;

/**
 * Quản trị viên quản lý bài tuyển kiểm duyệt viên và xét đơn ứng tuyển.
 * SecurityConfig đã giới hạn /api/admin/** cho ROLE_ADMIN; service kiểm tra lại lần nữa.
 */
@RestController
@RequestMapping("/api/admin/moderator-recruitments")
@RequiredArgsConstructor
public class AdminModeratorRecruitmentController {

    private final ModeratorRecruitmentService service;

    @GetMapping
    public ResponseEntity<?> list(Principal principal) {
        return run(() -> service.list(principal.getName()));
    }

    @PostMapping
    public ResponseEntity<?> create(@RequestBody(required = false) RecruitmentRequest body, Principal principal) {
        return run(() -> service.create(principal.getName(), body));
    }

    @PutMapping("/{id}")
    public ResponseEntity<?> update(@PathVariable Long id, @RequestBody(required = false) RecruitmentRequest body,
                                    Principal principal) {
        return run(() -> service.update(principal.getName(), id, body));
    }

    @PatchMapping("/{id}/status")
    public ResponseEntity<?> changeStatus(@PathVariable Long id, @RequestBody(required = false) StatusRequest body,
                                          Principal principal) {
        return run(() -> service.changeStatus(principal.getName(), id, body == null ? null : body.status()));
    }

    @PatchMapping("/{id}/featured")
    public ResponseEntity<?> setFeatured(@PathVariable Long id, @RequestBody(required = false) FeaturedRequest body,
                                         Principal principal) {
        return run(() -> service.setFeatured(principal.getName(), id, body == null ? null : body.featured()));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<?> delete(@PathVariable Long id, Principal principal) {
        return run(() -> {
            service.delete(principal.getName(), id);
            return "Đã xóa bài tuyển.";
        });
    }

    @GetMapping("/{id}/applications")
    public ResponseEntity<?> applications(@PathVariable Long id,
                                          @RequestParam(required = false) String status,
                                          Principal principal) {
        return run(() -> service.listApplications(principal.getName(), id, status));
    }

    @PutMapping("/applications/{applicationId}/approve")
    public ResponseEntity<?> approve(@PathVariable Long applicationId,
                                     @RequestBody(required = false) ApproveRequest body,
                                     Principal principal) {
        return run(() -> service.approve(principal.getName(), applicationId, body == null ? null : body.note()));
    }

    @PutMapping("/applications/{applicationId}/reject")
    public ResponseEntity<?> reject(@PathVariable Long applicationId,
                                    @RequestBody(required = false) RejectRequest body,
                                    Principal principal) {
        return run(() -> service.reject(principal.getName(), applicationId, body == null ? null : body.note()));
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
            return ResponseEntity.internalServerError().body("Lỗi quản lý tuyển kiểm duyệt viên: " + ApiErrors.safeMessage(e));
        }
    }
}
