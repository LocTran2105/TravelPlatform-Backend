package hcmute.edu.vn.backend.service;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

/** Kiểm tra các quy tắc nhập liệu dùng chung: mật khẩu, ô giờ điểm đến, nhận diện file ảnh / video. */
class InputValidationTest {

    // ---------------- Mật khẩu ----------------

    @Test
    void matKhauNganHoacTrongBiTuChoi() {
        assertThrows(Exception.class, () -> PasswordPolicy.requireValid(null));
        assertThrows(Exception.class, () -> PasswordPolicy.requireValid("   "));
        assertThrows(Exception.class, () -> PasswordPolicy.requireValid("1234567"));
        assertThrows(Exception.class, () -> PasswordPolicy.requireValid("a".repeat(73)));
    }

    @Test
    void matKhauHopLe() {
        assertDoesNotThrow(() -> PasswordPolicy.requireValid("12345678"));
        assertDoesNotThrow(() -> PasswordPolicy.requireValid("a".repeat(72)));
    }

    // ---------------- Ô giờ "08:00 - 10:00" ----------------

    @Test
    void oGioHopLe() throws Exception {
        assertNull(TripDestinationService.validateTimeRange(null));
        assertNull(TripDestinationService.validateTimeRange("  "));
        assertEquals("08:00", TripDestinationService.validateTimeRange(" 08:00 "));
        assertEquals("08:00 - 10:30", TripDestinationService.validateTimeRange("08:00 - 10:30"));
    }

    @Test
    void oGioSaiBiTuChoi() {
        assertThrows(Exception.class, () -> TripDestinationService.validateTimeRange("10:00 - 08:00"));
        assertThrows(Exception.class, () -> TripDestinationService.validateTimeRange("10:00 - 10:00"));
        assertThrows(Exception.class, () -> TripDestinationService.validateTimeRange("25:00"));
        assertThrows(Exception.class, () -> TripDestinationService.validateTimeRange("08:61"));
        assertThrows(Exception.class, () -> TripDestinationService.validateTimeRange("sáng"));
    }

    // ---------------- Nhận diện file ----------------

    private static byte[] bytes(int... values) {
        byte[] b = new byte[16];
        for (int i = 0; i < values.length; i++) b[i] = (byte) values[i];
        return b;
    }

    private static byte[] ftyp(String brand) {
        byte[] b = new byte[16];
        byte[] tag = ("ftyp" + brand).getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(tag, 0, b, 4, tag.length);
        return b;
    }

    @Test
    void nhanDungAnh() {
        assertEquals(MediaFileValidator.Kind.IMAGE, MediaFileValidator.classify(bytes(0xFF, 0xD8, 0xFF, 0xE0), 16));
        assertEquals(MediaFileValidator.Kind.IMAGE, MediaFileValidator.classify(bytes(0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A), 16));
        assertEquals(MediaFileValidator.Kind.IMAGE, MediaFileValidator.classify(ftyp("heic"), 16));
    }

    @Test
    void nhanDungVideo() {
        assertEquals(MediaFileValidator.Kind.VIDEO, MediaFileValidator.classify(ftyp("isom"), 16));
        assertEquals(MediaFileValidator.Kind.VIDEO, MediaFileValidator.classify(ftyp("qt  "), 16));
        assertEquals(MediaFileValidator.Kind.VIDEO, MediaFileValidator.classify(bytes(0x1A, 0x45, 0xDF, 0xA3), 16));
    }

    @Test
    void tuChoiFileKhac() {
        byte[] svg = "<svg xmlns=\"ht".getBytes(StandardCharsets.US_ASCII);
        assertNull(MediaFileValidator.classify(svg, svg.length));
        byte[] pdf = "%PDF-1.7".getBytes(StandardCharsets.US_ASCII);
        assertNull(MediaFileValidator.classify(pdf, pdf.length));
    }
}
