package hcmute.edu.vn.backend.config;

import hcmute.edu.vn.backend.security.AuthRateLimiter.LimitExceededException;
import hcmute.edu.vn.backend.service.InvitationException;
import hcmute.edu.vn.backend.service.TooManyReportsException;
import hcmute.edu.vn.backend.service.TripAccessException;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.NoSuchElementException;

/**
 * Xử lý lỗi chung cho mọi controller: lỗi nào controller không tự bắt thì về đây.
 *
 * Body luôn có dạng {"status": 403, "message": "...", "timestamp": "..."}; frontend đọc
 * error.response.data.message như các API khác. Lỗi hệ thống (500) KHÔNG trả chi tiết nội bộ
 * ra ngoài, chỉ ghi log đầy đủ ở server.
 * Các @ExceptionHandler riêng trong từng controller vẫn được ưu tiên hơn lớp này.
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);
    private static final String GENERIC_ERROR = "Hệ thống đang gặp sự cố. Vui lòng thử lại sau ít phút.";

    @ExceptionHandler(TripAccessException.class)
    public ResponseEntity<Map<String, Object>> tripAccess(TripAccessException e) {
        return body(e.getStatus(), e.getMessage());
    }

    @ExceptionHandler(InvitationException.class)
    public ResponseEntity<Map<String, Object>> invitation(InvitationException e) {
        return body(e.getStatus(), e.getMessage());
    }

    @ExceptionHandler({TooManyReportsException.class, LimitExceededException.class})
    public ResponseEntity<Map<String, Object>> tooMany(RuntimeException e) {
        return body(HttpStatus.TOO_MANY_REQUESTS, e.getMessage());
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<Map<String, Object>> accessDenied(AccessDeniedException e) {
        return body(HttpStatus.FORBIDDEN, "Bạn không có quyền thực hiện thao tác này.");
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<Map<String, Object>> unauthenticated(AuthenticationException e) {
        return body(HttpStatus.UNAUTHORIZED, "Vui lòng đăng nhập lại.");
    }

    @ExceptionHandler(NoSuchElementException.class)
    public ResponseEntity<Map<String, Object>> notFound(NoSuchElementException e) {
        return body(HttpStatus.NOT_FOUND, messageOr(e, "Không tìm thấy dữ liệu."));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, Object>> badRequest(IllegalArgumentException e) {
        return body(HttpStatus.BAD_REQUEST, messageOr(e, "Dữ liệu gửi lên không hợp lệ."));
    }

    /** Mọi lỗi còn lại: ghi log đầy đủ, trả câu chung (không lộ stack trace / câu SQL). */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, Object>> unexpected(Exception e, HttpServletRequest request) {
        ResponseStatus annotated = AnnotatedElementUtils.findMergedAnnotation(e.getClass(), ResponseStatus.class);
        if (annotated != null) {
            String reason = annotated.reason().isBlank() ? messageOr(e, null) : annotated.reason();
            return body(annotated.code(), reason);
        }
        log.error("Lỗi không mong muốn tại {} {}", request.getMethod(), request.getRequestURI(), e);
        return body(HttpStatus.INTERNAL_SERVER_ERROR, GENERIC_ERROR);
    }

    /** Lỗi chuẩn của Spring MVC (thiếu tham số, sai JSON, 404, 405, file quá lớn...): thêm trường message. */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception ex, Object body, HttpHeaders headers,
                                                             HttpStatusCode statusCode, WebRequest request) {
        if (body instanceof ProblemDetail problem
                && (problem.getProperties() == null || !problem.getProperties().containsKey("message"))) {
            // ResponseStatusException("lý do") do code tự ném: lý do đó là câu dành cho người dùng
            String message = ex instanceof org.springframework.web.server.ResponseStatusException rse
                    && rse.getReason() != null && !rse.getReason().isBlank()
                    ? rse.getReason()
                    : friendlyMessage(statusCode, problem.getDetail());
            problem.setProperty("message", message);
        }
        return super.handleExceptionInternal(ex, body, headers, statusCode, request);
    }

    private static String friendlyMessage(HttpStatusCode status, String detail) {
        return switch (status.value()) {
            case 400 -> "Dữ liệu gửi lên không hợp lệ.";
            case 404 -> "Không tìm thấy đường dẫn yêu cầu.";
            case 405 -> "Phương thức không được hỗ trợ.";
            case 413 -> "Tệp tải lên quá lớn.";
            case 415 -> "Định dạng dữ liệu không được hỗ trợ.";
            default -> detail != null ? detail : GENERIC_ERROR;
        };
    }

    private static String messageOr(Exception e, String fallback) {
        String message = e.getMessage();
        return message == null || message.isBlank() ? fallback : message;
    }

    private static ResponseEntity<Map<String, Object>> body(HttpStatusCode status, String message) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("status", status.value());
        payload.put("message", message);
        payload.put("timestamp", Instant.now().toString());
        return ResponseEntity.status(status).body(payload);
    }
}
