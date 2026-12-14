package hcmute.edu.vn.backend.service;

import com.cloudinary.Cloudinary;
import hcmute.edu.vn.backend.dto.PlaceReviewPageResponse;
import hcmute.edu.vn.backend.entity.PlaceReview;
import hcmute.edu.vn.backend.entity.User;
import hcmute.edu.vn.backend.entity.UserLike;
import hcmute.edu.vn.backend.repository.PlaceReviewMediaRepository;
import hcmute.edu.vn.backend.repository.PlaceReviewRepository;
import hcmute.edu.vn.backend.repository.UserLikeRepository;
import hcmute.edu.vn.backend.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.domain.Pageable;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Mô-đun REV – kiểm thử đơn vị PlaceReviewService (đánh giá địa điểm, AC-REV-01, AC-REV-02, UC_30).
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PlaceReviewServiceTest {

    private static final String EMAIL = "user.a@test.com";
    private static final String PLACE = "Hồ Xuân Hương";

    @Mock PlaceReviewRepository placeReviewRepository;
    @Mock PlaceReviewMediaRepository placeReviewMediaRepository;
    @Mock UserRepository userRepository;
    @Mock UserLikeRepository likeRepository;
    @Mock Cloudinary cloudinary;

    @InjectMocks PlaceReviewService service;

    private User user;

    @BeforeEach
    void setUp() {
        user = new User();
        user.setId(1L);
        user.setEmail(EMAIL);
        user.setFullName("Người dùng A");
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(placeReviewRepository.findByLocationNameAndUserId(anyString(), eq(1L))).thenReturn(Optional.empty());
        when(placeReviewRepository.save(any(PlaceReview.class))).thenAnswer(inv -> {
            PlaceReview r = inv.getArgument(0);
            if (r.getId() == null) r.setId(10L);
            return r;
        });
    }

    private PlaceReview review(long id, int rating, String status) {
        PlaceReview r = new PlaceReview();
        r.setId(id);
        r.setUser(user);
        r.setLocationName(PLACE);
        r.setRating(rating);
        r.setStatus(status);
        r.setCreatedAt(LocalDateTime.now());
        return r;
    }

    @Test
    @DisplayName("TC-REV-001 (đơn vị): Đánh giá 5 sao kèm nhận xét → lưu với đúng người, địa điểm, số sao")
    void validReview_isSaved() throws Exception {
        PlaceReview saved = service.addOrUpdateReview(PLACE, 5, "Rất đẹp", EMAIL, null);
        assertThat(saved.getUser()).isSameAs(user);
        assertThat(saved.getLocationName()).isEqualTo(PLACE);
        assertThat(saved.getRating()).isEqualTo(5);
        assertThat(saved.getContent()).isEqualTo("Rất đẹp");
        assertThat(saved.getStatus()).isEqualTo("PUBLISHED");
    }

    @Test
    @DisplayName("TC-REV-002 (đơn vị): Số sao 0, 6 hoặc thiếu → từ chối; 1 và 5 được chấp nhận")
    void ratingBoundaries() throws Exception {
        for (Integer bad : new Integer[]{0, 6, null}) {
            assertThatThrownBy(() -> service.addOrUpdateReview(PLACE, bad, null, EMAIL, null)).hasMessage("Số sao phải từ 1 đến 5");
        }
        assertThat(service.addOrUpdateReview(PLACE, 1, null, EMAIL, null).getRating()).isEqualTo(1);
        assertThat(service.addOrUpdateReview(PLACE, 5, null, EMAIL, null).getRating()).isEqualTo(5);
    }

    @Test
    @DisplayName("TC-REV-003: Nhận xét đúng 2.000 ký tự được chấp nhận; 2.001 ký tự bị từ chối")
    void contentBoundary() throws Exception {
        assertThat(service.addOrUpdateReview(PLACE, 4, "a".repeat(2000), EMAIL, null).getContent()).hasSize(2000);
        assertThatThrownBy(() -> service.addOrUpdateReview(PLACE, 4, "a".repeat(2001), EMAIL, null))
                .hasMessage("Nội dung đánh giá dài tối đa 2000 ký tự");
    }

    @Test
    @DisplayName("TC-REV-004: Tên địa điểm trống hoặc dài 256 ký tự → từ chối, không lưu")
    void locationName_isValidated() {
        assertThatThrownBy(() -> service.addOrUpdateReview(" ", 4, null, EMAIL, null)).hasMessage("Thiếu tên địa điểm hoặc tên quá dài");
        assertThatThrownBy(() -> service.addOrUpdateReview("a".repeat(256), 4, null, EMAIL, null)).hasMessage("Thiếu tên địa điểm hoặc tên quá dài");
        verify(placeReviewRepository, never()).save(any());
    }

    @Test
    @DisplayName("TC-REV-005 (đơn vị): Đánh giá lại cùng địa điểm → sửa đánh giá cũ (cùng id), không tạo đánh giá mới")
    void secondReview_updatesExisting() throws Exception {
        PlaceReview old = review(7L, 2, "PUBLISHED");
        when(placeReviewRepository.findByLocationNameAndUserId(PLACE, 1L)).thenReturn(Optional.of(old));
        PlaceReview saved = service.addOrUpdateReview(PLACE, 4, "Đổi ý", EMAIL, null);
        assertThat(saved.getId()).isEqualTo(7L);
        assertThat(saved.getRating()).isEqualTo(4);
        assertThat(saved.getContent()).isEqualTo("Đổi ý");
    }

    @Test
    @DisplayName("TC-REV-006: Đánh giá đã bị kiểm duyệt viên ẩn → không sửa hay đăng lại được")
    void hiddenReview_cannotBeEdited() {
        when(placeReviewRepository.findByLocationNameAndUserId(PLACE, 1L)).thenReturn(Optional.of(review(7L, 2, "HIDDEN")));
        assertThatThrownBy(() -> service.addOrUpdateReview(PLACE, 5, "Đăng lại", EMAIL, null))
                .hasMessageContaining("đã bị kiểm duyệt viên ẩn");
        verify(placeReviewRepository, never()).save(any());
    }

    @Test
    @DisplayName("TC-REV-007: Đính kèm 6 tệp → từ chối (tối đa 5), không tải lên, không lưu")
    void sixFiles_areRejected() {
        List<MultipartFile> files = new ArrayList<>();
        for (int i = 0; i < 6; i++) files.add(new MockMultipartFile("files", "a" + i + ".jpg", "image/jpeg", new byte[]{1, 2, 3}));
        assertThatThrownBy(() -> service.addOrUpdateReview(PLACE, 5, null, EMAIL, files))
                .hasMessage("Mỗi đánh giá chỉ được đính kèm tối đa 5 tệp");
        verify(placeReviewRepository, never()).save(any());
        org.mockito.Mockito.verifyNoInteractions(cloudinary);
    }

    @Test
    @DisplayName("TC-REV-008: Xem đánh giá: điểm trung bình 1 chữ số thập phân, phân bố đủ 1–5 sao, còn trang sau; size 100 → 30")
    void reviewPage_statsAndPaging() {
        when(placeReviewRepository.findPublishedPage(eq(PLACE), any(Pageable.class))).thenReturn(List.of(review(1L, 5, "PUBLISHED")));
        when(placeReviewRepository.countByRating(PLACE)).thenReturn(List.of(new Object[]{5, 2L}, new Object[]{4, 1L}));
        when(likeRepository.countByTargets(eq("REVIEW"), any())).thenReturn(List.<Object[]>of(new Object[]{1L, 3L}));
        when(likeRepository.findLikedTargetIds(eq(1L), eq("REVIEW"), any())).thenReturn(List.of(1L));

        PlaceReviewPageResponse page = service.getReviews(PLACE, EMAIL, 0, 1);
        assertThat(page.total()).isEqualTo(3);
        assertThat(page.average()).isEqualTo(4.7);
        assertThat(page.distribution()).containsEntry(1, 0L).containsEntry(4, 1L).containsEntry(5, 2L).hasSize(5);
        assertThat(page.hasMore()).isTrue();
        assertThat(page.items()).singleElement().satisfies(i -> {
            assertThat(i.getLikesCount()).isEqualTo(3);
            assertThat(i.isLikedByMe()).isTrue();
        });

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        service.getReviews(PLACE, null, -1, 100);
        verify(placeReviewRepository, org.mockito.Mockito.times(2)).findPublishedPage(eq(PLACE), pageable.capture());
        assertThat(pageable.getValue().getPageSize()).isEqualTo(30);
        assertThat(pageable.getValue().getPageNumber()).isZero();
    }

    @Test
    @DisplayName("TC-REV-009 (đơn vị): Thích đánh giá → LIKED; bấm lại → UNLIKED (xóa lượt thích)")
    void toggleLike() throws Exception {
        when(placeReviewRepository.findById(5L)).thenReturn(Optional.of(review(5L, 4, "PUBLISHED")));
        when(likeRepository.findByUserIdAndTargetTypeAndTargetId(1L, "REVIEW", 5L)).thenReturn(Optional.empty());
        assertThat(service.toggleLike(5L, EMAIL)).isEqualTo("LIKED");
        verify(likeRepository).save(any(UserLike.class));

        UserLike like = new UserLike();
        when(likeRepository.findByUserIdAndTargetTypeAndTargetId(1L, "REVIEW", 5L)).thenReturn(Optional.of(like));
        assertThat(service.toggleLike(5L, EMAIL)).isEqualTo("UNLIKED");
        verify(likeRepository).delete(like);
    }

    @Test
    @DisplayName("TC-REV-010: Thích đánh giá bị ẩn hoặc không tồn tại → “Không tìm thấy đánh giá”, không lưu lượt thích")
    void likeHiddenOrMissing_isRejected() {
        when(likeRepository.findByUserIdAndTargetTypeAndTargetId(eq(1L), eq("REVIEW"), anyLong())).thenReturn(Optional.empty());
        when(placeReviewRepository.findById(6L)).thenReturn(Optional.of(review(6L, 1, "HIDDEN")));
        when(placeReviewRepository.findById(404L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.toggleLike(6L, EMAIL)).hasMessage("Không tìm thấy đánh giá");
        assertThatThrownBy(() -> service.toggleLike(404L, EMAIL)).hasMessage("Không tìm thấy đánh giá");
        verify(likeRepository, never()).save(any());
    }
}
