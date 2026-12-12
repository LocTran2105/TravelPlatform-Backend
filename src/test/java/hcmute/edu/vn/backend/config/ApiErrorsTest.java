package hcmute.edu.vn.backend.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;

import java.util.NoSuchElementException;

import static org.assertj.core.api.Assertions.assertThat;

/** ApiErrors.safeMessage: chỉ trả thông báo nghiệp vụ, che lỗi kỹ thuật bằng câu chung. */
class ApiErrorsTest {

    private static final String GENERIC = "Có lỗi xảy ra. Vui lòng thử lại sau.";

    @Test
    @DisplayName("TC-MOD-040 (hồi quy BUG-6): lỗi thiếu quyền giữ nguyên thông báo cho người dùng")
    void accessDeniedMessageIsShown() {
        String msg = "Chỉ quản trị viên mới được kiểm duyệt nội dung của kiểm duyệt viên khác.";
        assertThat(ApiErrors.safeMessage(new AccessDeniedException(msg))).isEqualTo(msg);
    }

    @Test
    @DisplayName("Lỗi nghiệp vụ (Exception, IllegalArgument, NoSuchElement) giữ nguyên thông báo")
    void businessErrorsAreShown() {
        assertThat(ApiErrors.safeMessage(new Exception("Không tìm thấy chuyến đi"))).isEqualTo("Không tìm thấy chuyến đi");
        assertThat(ApiErrors.safeMessage(new IllegalArgumentException("Sai dữ liệu"))).isEqualTo("Sai dữ liệu");
        assertThat(ApiErrors.safeMessage(new NoSuchElementException("Không có"))).isEqualTo("Không có");
    }

    @Test
    @DisplayName("Lỗi kỹ thuật (NullPointer, Runtime) bị che bằng câu chung, không lộ chi tiết")
    void technicalErrorsAreHidden() {
        assertThat(ApiErrors.safeMessage(new NullPointerException("x is null"))).isEqualTo(GENERIC);
        assertThat(ApiErrors.safeMessage(new RuntimeException("SQL syntax error near users"))).isEqualTo(GENERIC);
    }
}
