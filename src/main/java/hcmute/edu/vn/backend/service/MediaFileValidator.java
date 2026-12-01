package hcmute.edu.vn.backend.service;

import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Locale;
import java.util.Set;

/**
 * Kiểm tra file ảnh / video người dùng tải lên theo NỘI DUNG THẬT (magic bytes) và dung lượng,
 * không tin hoàn toàn vào Content-Type do trình duyệt gửi. Không nhận SVG (có thể chứa script).
 *
 * Ảnh: JPEG, PNG, WEBP, GIF, HEIC/AVIF (ảnh iPhone). Video: MP4/MOV (hộp "ftyp"), WEBM.
 */
public final class MediaFileValidator {

    public enum Kind { IMAGE, VIDEO }

    public static final long MAX_IMAGE_BYTES = 10L * 1024 * 1024;
    public static final long MAX_VIDEO_BYTES = 50L * 1024 * 1024;

    /** Nhãn "ftyp" của định dạng ảnh dạng HEIF (ảnh iPhone, AVIF). */
    private static final Set<String> IMAGE_BRANDS = Set.of("heic", "heix", "hevc", "heim", "heis", "mif1", "msf1", "avif");

    private MediaFileValidator() {
    }

    /** Chỉ nhận ảnh. */
    public static void requireImage(MultipartFile file) {
        if (check(file) != Kind.IMAGE) {
            throw new IllegalArgumentException("File tải lên phải là hình ảnh (JPG, PNG, WEBP, GIF, HEIC).");
        }
    }

    /** Nhận ảnh hoặc video; trả về loại file. Ném IllegalArgumentException kèm thông báo tiếng Việt. */
    public static Kind check(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("File tải lên không hợp lệ.");
        }
        String contentType = file.getContentType() == null ? "" : file.getContentType().toLowerCase(Locale.ROOT);
        if (contentType.contains("svg")) {
            throw new IllegalArgumentException("Không hỗ trợ ảnh SVG.");
        }

        Kind kind = sniff(file);
        if (kind == null) {
            throw new IllegalArgumentException("Chỉ hỗ trợ ảnh (JPG, PNG, WEBP, GIF, HEIC) và video (MP4, MOV, WEBM).");
        }
        long limit = kind == Kind.IMAGE ? MAX_IMAGE_BYTES : MAX_VIDEO_BYTES;
        if (file.getSize() > limit) {
            throw new IllegalArgumentException(kind == Kind.IMAGE
                    ? "Ảnh quá lớn (tối đa " + (MAX_IMAGE_BYTES / 1024 / 1024) + "MB)."
                    : "Video quá lớn (tối đa " + (MAX_VIDEO_BYTES / 1024 / 1024) + "MB).");
        }
        return kind;
    }

    private static Kind sniff(MultipartFile file) {
        byte[] h = new byte[16];
        int n;
        try (InputStream in = file.getInputStream()) {
            n = in.readNBytes(h, 0, h.length);
        } catch (IOException e) {
            throw new UncheckedIOException("Không đọc được file tải lên.", e);
        }
        return classify(h, n);
    }

    static Kind classify(byte[] h, int n) {
        if (n >= 3 && (h[0] & 0xFF) == 0xFF && (h[1] & 0xFF) == 0xD8 && (h[2] & 0xFF) == 0xFF) return Kind.IMAGE; // JPEG
        if (n >= 8 && (h[0] & 0xFF) == 0x89 && h[1] == 'P' && h[2] == 'N' && h[3] == 'G') return Kind.IMAGE;      // PNG
        if (n >= 6 && h[0] == 'G' && h[1] == 'I' && h[2] == 'F' && h[3] == '8') return Kind.IMAGE;                // GIF
        if (n >= 12 && h[0] == 'R' && h[1] == 'I' && h[2] == 'F' && h[3] == 'F'
                && h[8] == 'W' && h[9] == 'E' && h[10] == 'B' && h[11] == 'P') return Kind.IMAGE;                 // WEBP
        if (n >= 4 && (h[0] & 0xFF) == 0x1A && (h[1] & 0xFF) == 0x45
                && (h[2] & 0xFF) == 0xDF && (h[3] & 0xFF) == 0xA3) return Kind.VIDEO;                            // WEBM/MKV
        if (n >= 12 && h[4] == 'f' && h[5] == 't' && h[6] == 'y' && h[7] == 'p') {                               // ISO BMFF
            String brand = new String(h, 8, 4, java.nio.charset.StandardCharsets.US_ASCII).toLowerCase(Locale.ROOT);
            return IMAGE_BRANDS.contains(brand) ? Kind.IMAGE : Kind.VIDEO;                                      // HEIC/AVIF hoặc MP4/MOV
        }
        return null;
    }
}
