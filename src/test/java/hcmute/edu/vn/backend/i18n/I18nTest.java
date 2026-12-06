package hcmute.edu.vn.backend.i18n;

import hcmute.edu.vn.backend.dto.EmailVerificationDtos.CodeSentResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.http.server.ServletServerHttpResponse;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.text.Normalizer;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Dịch thông báo backend theo Accept-Language. */
class I18nTest {

    private final LocalizedResponseAdvice advice = new LocalizedResponseAdvice();

    @AfterEach
    void clear() {
        RequestContextHolder.resetRequestAttributes();
    }

    private static MockHttpServletRequest request(String acceptLanguage) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        if (acceptLanguage != null) request.addHeader("Accept-Language", acceptLanguage);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        return request;
    }

    private Object write(Object body, String acceptLanguage) {
        MockHttpServletRequest request = request(acceptLanguage);
        return advice.beforeBodyWrite(body, null, MediaType.APPLICATION_JSON, null,
                new ServletServerHttpRequest(request), new ServletServerHttpResponse(new MockHttpServletResponse()));
    }

    @Test
    void chonNgonNguTheoHeader() {
        assertTrue(I18n.isEnglish(request("en")));
        assertTrue(I18n.isEnglish(request("en-US,en;q=0.9,vi;q=0.8")));
        assertFalse(I18n.isEnglish(request("vi")));
        assertFalse(I18n.isEnglish(request("vi-VN,vi;q=0.9,en;q=0.8")));
        assertFalse(I18n.isEnglish(request(null)));
        assertFalse(I18n.isEnglish(request("not a header;;")));
    }

    @Test
    void ngoaiRequestLuonLaTiengViet() {
        RequestContextHolder.resetRequestAttributes();
        assertEquals("Email đã được sử dụng", I18n.tr("Email đã được sử dụng"));
    }

    @Test
    void dichCauCoDinhVaMau() {
        assertEquals("This email is already in use", I18n.toEnglish("Email đã được sử dụng"));
        assertEquals("Password must be at least 8 characters.", I18n.toEnglish("Mật khẩu cần ít nhất 8 ký tự."));
        assertEquals("Incorrect code. You have 3 attempts left.", I18n.toEnglish("Mã xác nhận không đúng. Bạn còn 3 lần thử."));
        // Mẫu lồng nhau: "Lỗi: {0}" bọc một câu khác cũng có trong từ điển
        assertEquals("Error: Incorrect email or password", I18n.toEnglish("Lỗi: Email hoặc mật khẩu không chính xác"));
        // Lý do khóa do admin nhập: giữ nguyên
        assertEquals("Your account has been locked. Reason: spam quá nhiều",
                I18n.toEnglish("Tài khoản của bạn đã bị khóa. Lý do: spam quá nhiều"));
        // Câu chưa có trong từ điển: giữ nguyên tiếng Việt
        assertEquals("Câu chưa dịch", I18n.toEnglish("Câu chưa dịch"));
    }

    @Test
    void lyDoGoiYVaNhanNguonCuaTroLyAi() {
        assertEquals("Rated 4.5/5", I18n.toEnglish("Đánh giá 4.5/5"));
        assertEquals("About 1.2 km from the center", I18n.toEnglish("Cách khu vực trung tâm khoảng 1.2 km"));
        assertEquals("Place found in the destination", I18n.toEnglish("Địa điểm được tìm thấy tại điểm đến"));
        assertEquals("Place found in Đà Lạt", I18n.toEnglish("Địa điểm được tìm thấy tại Đà Lạt"), "tên điểm đến giữ nguyên");
        assertEquals("On the map · AI suggested", I18n.toEnglish("Có trên bản đồ · AI gợi ý"));
        assertEquals("Reference · location not verified", I18n.toEnglish("Tham khảo · chưa xác minh vị trí"));
    }

    @Test
    void thongBaoCuaDoiTacAdminKiemDuyetVaThoiTiet() {
        // Nhãn trường được dịch tiếp bên trong mẫu "{0} không được để trống."
        assertEquals("Legal name is required.", I18n.toEnglish("Tên pháp lý không được để trống."));
        assertEquals("Tax code cannot exceed 50 characters.", I18n.toEnglish("Mã số thuế không được vượt quá 50 ký tự."));
        assertEquals("You do not have permission to delete this post.", I18n.toEnglish("Bạn không có quyền xóa bài viết này."));
        // Tiền tố lỗi của controller bọc câu của service
        assertEquals("Could not post the comment: Comment not found",
                I18n.toEnglish("Lỗi gửi bình luận: Bình luận không tồn tại"));
        assertEquals("This user is already a moderator.", I18n.toEnglish("Người dùng này đã là kiểm duyệt viên."));
        assertEquals("The room is fully booked for the dates you chose.",
                I18n.toEnglish("Phòng đã hết chỗ trong khoảng thời gian bạn chọn."));
        assertEquals("Possible rain (40%)", I18n.toEnglish("Có thể mưa (40%)"));
        assertEquals("Partly sunny", I18n.toEnglish("Nắng xen mây"));
    }

    @Test
    void chuVietDangToHopVanKhop() {
        String decomposed = Normalizer.normalize("Email đã được sử dụng", Normalizer.Form.NFD);
        assertEquals("This email is already in use", I18n.toEnglish(decomposed));
    }

    @Test
    void responseTiengVietKhongBiDoi() {
        Map<String, Object> body = Map.of("message", "Email đã được sử dụng");
        assertSame(body, write(body, "vi"));
        assertEquals("Lỗi: Email đã được sử dụng", write("Lỗi: Email đã được sử dụng", null));
    }

    @Test
    void responseTiengAnh() {
        assertEquals("Error: This email is already in use", write("Lỗi: Email đã được sử dụng", "en"));

        Object map = write(Map.of("message", "Đổi mật khẩu thành công", "token", "abc"), "en");
        assertEquals(Map.of("message", "Password changed successfully", "token", "abc"), map);

        ProblemDetail problem = ProblemDetail.forStatus(HttpStatus.NOT_FOUND);
        problem.setProperty("message", "Không tìm thấy đường dẫn yêu cầu.");
        assertEquals("The requested address was not found.",
                ((ProblemDetail) write(problem, "en")).getProperties().get("message"));

        CodeSentResponse sent = new CodeSentResponse("Đang gửi mã xác nhận tới a@b.com.", "a@b.com", 10, 60, "id-1");
        CodeSentResponse translated = (CodeSentResponse) write(sent, "en");
        assertEquals("Sending a verification code to a@b.com.", translated.message());
        assertEquals("a@b.com", translated.email());
        assertEquals("id-1", translated.deliveryId());
    }
}
