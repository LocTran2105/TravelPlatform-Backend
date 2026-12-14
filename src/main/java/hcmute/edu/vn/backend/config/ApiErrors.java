package hcmute.edu.vn.backend.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.NoSuchElementException;

/**
 * Thông báo lỗi an toàn để trả cho người dùng.
 *
 * Lỗi nghiệp vụ do code tự ném (Exception / IllegalArgumentException / ... với câu tiếng Việt, hoặc exception
 * riêng của dự án) thì giữ nguyên thông báo. Lỗi hệ thống (SQL, NullPointerException, lỗi thư viện...) có thể
 * chứa chi tiết nội bộ nên chỉ ghi log và trả câu chung chung.
 */
public final class ApiErrors {

    private static final Logger log = LoggerFactory.getLogger(ApiErrors.class);
    public static final String GENERIC = "Có lỗi xảy ra. Vui lòng thử lại sau.";

    private ApiErrors() {
    }

    public static String safeMessage(Throwable e) {
        if (e == null) return GENERIC;
        String message = e.getMessage();
        if (isBusinessError(e) && message != null && !message.isBlank()) {
            return message;
        }
        log.error("Lỗi không mong đợi", e);
        return GENERIC;
    }

    private static boolean isBusinessError(Throwable e) {
        Class<?> type = e.getClass();
        return type == Exception.class
                || type == IllegalArgumentException.class
                || type == IllegalStateException.class
                || type == SecurityException.class
                // Dịch vụ tự ném khi người dùng không đủ quyền: thông báo được viết cho người dùng đọc
                || type == org.springframework.security.access.AccessDeniedException.class
                || e instanceof NoSuchElementException
                || type.getName().startsWith("hcmute.edu.vn.backend.");
    }
}
