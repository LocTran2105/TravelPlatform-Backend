package hcmute.edu.vn.backend.service;

import hcmute.edu.vn.backend.service.EmailAddressPolicy.DnsVerdict;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/** Đăng ký chỉ nhận email nhận được thư thật (UC_01). DNS được giả lập, không gọi mạng. */
class EmailAddressPolicyTest {

    private static final DemoAccountPolicy DEMO = new DemoAccountPolicy("example.com");

    /** Chính sách với DNS giả: tên miền nằm trong map trả kết quả tương ứng, còn lại coi như nhận thư. */
    private static EmailAddressPolicy policy(Map<String, DnsVerdict> dns) {
        return new EmailAddressPolicy(DEMO, "", true, false,
                domain -> dns.getOrDefault(domain, DnsVerdict.ACCEPTS_MAIL));
    }

    private static String errorOf(EmailAddressPolicy p, String email) {
        Exception e = assertThrows(Exception.class, () -> p.requireDeliverable(email));
        return e.getMessage();
    }

    @ParameterizedTest
    @ValueSource(strings = {"nguyenvana@gmail.com", "a.b+travel@student.hcmute.edu.vn", "x_y-z@outlook.com", "a@b.io"})
    @DisplayName("TC-AUTH-060: Email thật đúng cú pháp được nhận")
    void emailThatDuocNhan(String email) {
        assertDoesNotThrow(() -> policy(Map.of()).requireDeliverable(email));
    }

    @ParameterizedTest
    @ValueSource(strings = {"khongcoacong", "@gmail.com", "a@", "a..b@gmail.com", ".a@gmail.com", "a.@gmail.com",
            "a b@gmail.com", "a@gmail", "a@-gmail.com", "a@gmail.c0m", "tên@gmail.com"})
    @DisplayName("TC-AUTH-061: Email sai cú pháp bị từ chối")
    void saiCuPhap(String email) {
        assertEquals("Email không hợp lệ", errorOf(policy(Map.of()), email));
    }

    @Test
    @DisplayName("TC-AUTH-062: Email rỗng bị từ chối")
    void emailRong() {
        assertEquals("Vui lòng nhập email", errorOf(policy(Map.of()), ""));
        assertEquals("Vui lòng nhập email", errorOf(policy(Map.of()), null));
    }

    @Test
    @DisplayName("TC-AUTH-063: Biên độ dài phần trước @ (64 nhận, 65 từ chối)")
    void bienDoDai() {
        EmailAddressPolicy p = policy(Map.of());
        assertDoesNotThrow(() -> p.requireDeliverable("a".repeat(64) + "@gmail.com"));
        assertEquals("Email không hợp lệ", errorOf(p, "a".repeat(65) + "@gmail.com"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"dlcf99@example.com", "a@example.org", "a@sub.example.net", "a@may.test", "a@x.invalid",
            "a@host.localhost"})
    @DisplayName("TC-AUTH-064: Email thử nghiệm (example.com, .test...) không đăng ký mới được")
    void emailThuNghiem(String email) {
        assertEquals("Vui lòng dùng email thật của bạn, không dùng email thử nghiệm", errorOf(policy(Map.of()), email));
    }

    @ParameterizedTest
    @ValueSource(strings = {"a@mailinator.com", "a@yopmail.com", "a@10minutemail.com", "a@temp-mail.org"})
    @DisplayName("TC-AUTH-065: Hộp thư dùng một lần bị từ chối")
    void hopThuDungMotLan(String email) {
        assertTrue(errorOf(policy(Map.of()), email).startsWith("Không nhận email tạm thời"));
    }

    @Test
    @DisplayName("TC-AUTH-066: Tên miền chặn thêm qua cấu hình (kể cả tên miền con)")
    void chanThemQuaCauHinh() {
        EmailAddressPolicy p = new EmailAddressPolicy(DEMO, " spam.vn , @rac.com", false, false,
                d -> DnsVerdict.ACCEPTS_MAIL);
        assertTrue(errorOf(p, "a@mail.spam.vn").startsWith("Không nhận email tạm thời"));
        assertTrue(errorOf(p, "a@rac.com").startsWith("Không nhận email tạm thời"));
        assertDoesNotThrow(() -> p.requireDeliverable("a@notspam.vn"));
    }

    @Test
    @DisplayName("TC-AUTH-067: Gõ nhầm gmial.com thì gợi ý gmail.com")
    void goNhamTenMien() {
        assertEquals("Tên miền email có vẻ bị gõ nhầm. Có phải bạn muốn nhập loc@gmail.com?",
                errorOf(policy(Map.of()), "loc@gmial.com"));
    }

    @Test
    @DisplayName("TC-AUTH-068: Tên miền không tồn tại hoặc không nhận thư bị từ chối")
    void tenMienKhongNhanThu() {
        EmailAddressPolicy p = policy(Map.of("khongtontai-xyz.com", DnsVerdict.NOT_FOUND,
                "khongnhanthu.com", DnsVerdict.NO_MAIL));
        assertTrue(errorOf(p, "a@khongtontai-xyz.com").startsWith("Tên miền email không tồn tại"));
        assertTrue(errorOf(p, "a@khongnhanthu.com").startsWith("Tên miền email này không nhận được thư"));
    }

    @Test
    @DisplayName("TC-AUTH-069: Mạng lỗi khi tra DNS thì vẫn cho đăng ký (mã OTP vẫn xác minh) và không ghi nhớ kết quả")
    void loiMangThiChoQua() {
        AtomicInteger calls = new AtomicInteger();
        EmailAddressPolicy p = new EmailAddressPolicy(DEMO, "", true, false, d -> {
            calls.incrementAndGet();
            return DnsVerdict.UNKNOWN;
        });
        assertDoesNotThrow(() -> p.requireDeliverable("a@congty.vn"));
        assertDoesNotThrow(() -> p.requireDeliverable("b@congty.vn"));
        assertEquals(2, calls.get());
    }

    @Test
    @DisplayName("TC-AUTH-070: Kết quả DNS chắc chắn được ghi nhớ theo tên miền")
    void ghiNhoKetQuaDns() {
        AtomicInteger calls = new AtomicInteger();
        EmailAddressPolicy p = new EmailAddressPolicy(DEMO, "", true, false, d -> {
            calls.incrementAndGet();
            return DnsVerdict.ACCEPTS_MAIL;
        });
        assertDoesNotThrow(() -> p.requireDeliverable("a@congty.vn"));
        assertDoesNotThrow(() -> p.requireDeliverable("b@congty.vn"));
        assertEquals(1, calls.get());
    }

    @Test
    @DisplayName("TC-AUTH-071: Tắt kiểm tra DNS thì không tra mạng")
    void tatKiemTraDns() {
        EmailAddressPolicy p = new EmailAddressPolicy(DEMO, "", false, false, d -> {
            throw new AssertionError("không được tra DNS");
        });
        assertDoesNotThrow(() -> p.requireDeliverable("a@congty.vn"));
    }

    @Test
    @DisplayName("TC-AUTH-072: Chỉ khi bật ALLOW_DEMO_SIGNUP mới đăng ký được email demo")
    void batDangKyDemo() {
        EmailAddressPolicy off = policy(Map.of());
        assertFalse(off.isAllowedDemoSignup("dlcf99@example.com"));

        EmailAddressPolicy on = new EmailAddressPolicy(DEMO, "", true, true, d -> DnsVerdict.NOT_FOUND);
        assertTrue(on.isAllowedDemoSignup("dlcf99@example.com"));
        assertDoesNotThrow(() -> on.requireDeliverable("dlcf99@example.com"));
        assertFalse(on.isAllowedDemoSignup("ban@gmail.com"));
    }

    @Test
    @DisplayName("Chuẩn hóa: cắt khoảng trắng, viết thường tên miền, giữ phần trước @")
    void chuanHoa() {
        assertEquals("Loc.Tran@gmail.com", EmailAddressPolicy.normalize("  Loc.Tran@GMail.COM "));
        assertEquals("", EmailAddressPolicy.normalize(null));
    }

    @Test
    @DisplayName("Null MX (RFC 7505) nghĩa là tên miền không nhận thư")
    void nullMx() {
        assertTrue(EmailAddressPolicy.JndiMailDomainResolver.isNullMx("0 ."));
        assertFalse(EmailAddressPolicy.JndiMailDomainResolver.isNullMx("10 mx.google.com."));
    }
}
