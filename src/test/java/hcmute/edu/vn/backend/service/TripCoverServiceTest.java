package hcmute.edu.vn.backend.service;

import hcmute.edu.vn.backend.entity.CoverImage;
import hcmute.edu.vn.backend.entity.Trip;
import hcmute.edu.vn.backend.repository.CoverImageRepository;
import hcmute.edu.vn.backend.repository.TripRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.InstanceOfAssertFactories.type;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Mô-đun TRIP – kiểm thử đơn vị TripCoverService: chọn, tải lên và gỡ ảnh bìa (UC_18, AC-TRIP-11). Cloudinary được giả lập. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class TripCoverServiceTest {

    private static final String OLD = "https://res.cloudinary.com/demo/old.jpg";
    private static final String NEW = "https://res.cloudinary.com/demo/new.jpg";

    @Mock TripAccessService access;
    @Mock TripRepository tripRepository;
    @Mock CoverImageRepository coverImageRepository;
    @Mock CoverImageService coverImageService;
    @Mock CloudinaryService cloudinaryService;

    @InjectMocks TripCoverService service;

    private Trip trip;

    @BeforeEach
    void setUp() throws Exception {
        trip = new Trip();
        trip.setId(7L);
        trip.setCoverImageUrl(OLD);
        when(access.requireEdit(7L, "a@test.com")).thenReturn(trip);
        when(access.requireEdit(7L, "viewer@test.com"))
                .thenThrow(new TripAccessException(HttpStatus.FORBIDDEN, "Bạn chỉ có quyền xem chuyến đi này"));
        when(cloudinaryService.uploadFile(any(), eq("trip_covers"))).thenReturn(NEW);
    }

    /** Ảnh giả có phần đầu tệp (magic bytes) đúng định dạng, dài đúng size byte. */
    private static MockMultipartFile image(String contentType, int size) {
        byte[] head = switch (contentType) {
            case "image/jpeg" -> new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};
            case "image/png" -> new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};
            default -> "RIFF0000WEBP".getBytes(StandardCharsets.US_ASCII);
        };
        return new MockMultipartFile("file", "cover", contentType, Arrays.copyOf(head, size));
    }

    private void assertRejected(MockMultipartFile file, HttpStatus status) throws Exception {
        assertThatThrownBy(() -> service.upload(7L, file, "a@test.com"))
                .asInstanceOf(type(TripAccessException.class))
                .extracting(TripAccessException::getStatus).isEqualTo(status);
        assertThat(trip.getCoverImageUrl()).isEqualTo(OLD);
        verify(cloudinaryService, never()).uploadFile(any(), anyString());
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @ValueSource(strings = {"image/jpeg", "image/png", "image/webp"})
    @DisplayName("TC-TRIP-043: Tải ảnh JPG, PNG hoặc WEBP hợp lệ → lưu đường dẫn Cloudinary làm ảnh bìa")
    void upload_validImage(String contentType) throws Exception {
        assertThat(service.upload(7L, image(contentType, 1024), "a@test.com")).containsEntry("coverImageUrl", NEW);
        assertThat(trip.getCoverImageUrl()).isEqualTo(NEW);
        verify(tripRepository).save(trip);
    }

    @Test
    @DisplayName("TC-TRIP-047: Tệp rỗng → 400; sai loại hoặc nội dung không phải ảnh → 415; ảnh bìa cũ giữ nguyên")
    void upload_invalidFile() throws Exception {
        assertRejected(new MockMultipartFile("file", "rong.png", "image/png", new byte[0]), HttpStatus.BAD_REQUEST);
        assertRejected(new MockMultipartFile("file", "a.gif", "image/gif", "GIF89a".getBytes(StandardCharsets.US_ASCII)),
                HttpStatus.UNSUPPORTED_MEDIA_TYPE);
        assertRejected(new MockMultipartFile("file", "gia.png", "image/png", "<script>alert(1)</script>".getBytes(StandardCharsets.UTF_8)),
                HttpStatus.UNSUPPORTED_MEDIA_TYPE);
    }

    @Test
    @DisplayName("TC-TRIP-048: Ảnh đúng 5 MB được nhận; lớn hơn 1 byte → 413")
    void upload_sizeBoundary() throws Exception {
        int max = (int) TripCoverService.MAX_UPLOAD_BYTES;
        assertRejected(image("image/jpeg", max + 1), HttpStatus.PAYLOAD_TOO_LARGE);
        assertThat(service.upload(7L, image("image/jpeg", max), "a@test.com")).containsEntry("coverImageUrl", NEW);
    }

    @Test
    @DisplayName("TC-TRIP-049: Cloudinary không trả đường dẫn → 502, ảnh bìa cũ giữ nguyên")
    void upload_cloudinaryFailure() throws Exception {
        when(cloudinaryService.uploadFile(any(), anyString())).thenReturn(" ");
        assertThatThrownBy(() -> service.upload(7L, image("image/png", 100), "a@test.com"))
                .asInstanceOf(type(TripAccessException.class))
                .extracting(TripAccessException::getStatus).isEqualTo(HttpStatus.BAD_GATEWAY);
        assertThat(trip.getCoverImageUrl()).isEqualTo(OLD);
        verify(tripRepository, never()).save(any());
    }

    @Test
    @DisplayName("TC-TRIP-042/046 (đơn vị): Chọn ảnh trong thư viện; thiếu mã ảnh → 400, ảnh không còn trong thư viện → 404")
    void setFromLibrary() {
        CoverImage image = new CoverImage();
        image.setImageUrl(NEW);
        when(coverImageRepository.findByIdAndActiveTrue(3L)).thenReturn(Optional.of(image));
        when(coverImageRepository.findByIdAndActiveTrue(4L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.setFromLibrary(7L, null, "a@test.com"))
                .asInstanceOf(type(TripAccessException.class))
                .extracting(TripAccessException::getStatus).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThatThrownBy(() -> service.setFromLibrary(7L, 4L, "a@test.com"))
                .asInstanceOf(type(TripAccessException.class))
                .extracting(TripAccessException::getStatus).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(trip.getCoverImageUrl()).isEqualTo(OLD);

        assertThat(service.setFromLibrary(7L, 3L, "a@test.com")).containsEntry("coverImageUrl", NEW);
    }

    @Test
    @DisplayName("TC-TRIP-045 (đơn vị): Người chỉ xem không chọn, tải lên hay gỡ được ảnh bìa")
    void viewer_isForbidden() {
        assertThatThrownBy(() -> service.setFromLibrary(7L, 3L, "viewer@test.com")).isInstanceOf(TripAccessException.class);
        assertThatThrownBy(() -> service.upload(7L, image("image/png", 100), "viewer@test.com")).isInstanceOf(TripAccessException.class);
        assertThatThrownBy(() -> service.remove(7L, "viewer@test.com")).isInstanceOf(TripAccessException.class);
        verifyNoInteractions(cloudinaryService, coverImageRepository);
        assertThat(trip.getCoverImageUrl()).isEqualTo(OLD);
    }
}
