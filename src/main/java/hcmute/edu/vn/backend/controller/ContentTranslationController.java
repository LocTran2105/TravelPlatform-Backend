package hcmute.edu.vn.backend.controller;

import hcmute.edu.vn.backend.service.ContentTranslationService;
import hcmute.edu.vn.backend.service.ContentTranslationService.TranslationResponse;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;

/**
 * "Xem bản dịch" của caption bài viết / bình luận.
 * GET /api/translations/post/{id}?lang=en, GET /api/translations/comment/{id}?lang=vi
 * Khách cũng dùng được (như xem bài công khai); quyền xem bài vẫn được kiểm tra.
 * Lỗi (404 không xem được, 429 dịch quá nhiều, 503 AI bận) đi qua GlobalExceptionHandler.
 */
@RestController
@RequestMapping("/api/translations")
@RequiredArgsConstructor
public class ContentTranslationController {

    private final ContentTranslationService translationService;

    @GetMapping("/{type}/{id:\\d+}")
    public TranslationResponse translate(@PathVariable String type, @PathVariable Long id,
                                         @RequestParam String lang, Principal principal,
                                         HttpServletRequest request) {
        String email = principal != null ? principal.getName() : null;
        String clientKey = email != null ? "user:" + email : "ip:" + request.getRemoteAddr();
        return translationService.translate(type, id, lang, email, clientKey);
    }
}
