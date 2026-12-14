package hcmute.edu.vn.backend.service;

import hcmute.edu.vn.backend.dto.ReviewRequest;
import hcmute.edu.vn.backend.dto.ReviewResponse;
import hcmute.edu.vn.backend.entity.Trip;
import hcmute.edu.vn.backend.entity.TripReview;
import hcmute.edu.vn.backend.entity.User;
import hcmute.edu.vn.backend.repository.TripRepository;
import hcmute.edu.vn.backend.repository.TripReviewRepository;
import hcmute.edu.vn.backend.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.http.HttpStatus;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Mô-đun REV – kiểm thử đơn vị TripReviewService (đánh giá chuyến đi, AC-REV-03, UC_31).
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class TripReviewServiceTest {

    private static final Long TRIP_ID = 7L;
    private static final String EDITOR = "editor@test.com";

    @Mock TripReviewRepository tripReviewRepository;
    @Mock TripRepository tripRepository;
    @Mock UserRepository userRepository;
    @Mock TripAccessService accessService;
    @Mock TripService tripService;

    @InjectMocks TripReviewService service;

    private Trip trip;
    private User editor;

    @BeforeEach
    void setUp() {
        trip = new Trip();
        trip.setId(TRIP_ID);
        trip.setEndDate(LocalDate.now().minusDays(1));
        editor = new User();
        editor.setId(2L);
        editor.setEmail(EDITOR);
        editor.setFullName("Người chỉnh sửa");
        when(tripRepository.findById(TRIP_ID)).thenReturn(Optional.of(trip));
        when(userRepository.findByEmail(EDITOR)).thenReturn(Optional.of(editor));
        when(accessService.roleOf(trip, EDITOR)).thenReturn("EDITOR");
        when(accessService.roleOf(trip, "owner@test.com")).thenReturn("OWNER");
        when(accessService.roleOf(trip, "viewer@test.com")).thenReturn("VIEWER");
        when(tripReviewRepository.findByTripIdAndUserId(anyLong(), anyLong())).thenReturn(Optional.empty());
        when(tripReviewRepository.saveAndFlush(any(TripReview.class))).thenAnswer(inv -> {
            TripReview r = inv.getArgument(0);
            if (r.getId() == null) r.setId(30L);
            return r;
        });
        when(tripReviewRepository.statsByTripId(TRIP_ID)).thenReturn(List.<Object[]>of(new Object[]{3L, 4.3333}));
    }

    private static ReviewRequest req(Integer rating, String comment) {
        ReviewRequest r = new ReviewRequest();
        r.setRating(rating == null ? null : rating.byteValue());
        r.setComment(comment);
        return r;
    }

    @Test
    @DisplayName("TC-REV-011 (đơn vị): Thành viên đánh giá chuyến đi đã kết thúc → lưu; số đánh giá và điểm trung bình (làm tròn 0,1) cập nhật")
    void memberReviewsFinishedTrip() throws Exception {
        ReviewResponse res = service.addOrUpdateReview(TRIP_ID, req(5, "  Tuyệt vời  "), EDITOR);
        assertThat(res.getRating()).isEqualTo((byte) 5);
        assertThat(res.getComment()).isEqualTo("Tuyệt vời");
        assertThat(res.getUserId()).isEqualTo(2L);
        assertThat(trip.getTotalReviews()).isEqualTo(3);
        assertThat(trip.getAverageRating()).isEqualTo(4.3);
        verify(tripRepository).save(trip);
    }

    @Test
    @DisplayName("TC-REV-012 (đơn vị): Chuyến đi chưa kết thúc (hoặc không có ngày kết thúc) → từ chối; kết thúc hôm nay thì được")
    void tripNotFinished_isRejected() throws Exception {
        trip.setEndDate(LocalDate.now().plusDays(1));
        assertThatThrownBy(() -> service.addOrUpdateReview(TRIP_ID, req(4, null), EDITOR))
                .hasMessage("Bạn có thể đánh giá khi chuyến đi đã kết thúc.");
        trip.setEndDate(null);
        assertThatThrownBy(() -> service.addOrUpdateReview(TRIP_ID, req(4, null), EDITOR))
                .hasMessage("Bạn có thể đánh giá khi chuyến đi đã kết thúc.");
        trip.setEndDate(LocalDate.now());
        assertThat(service.addOrUpdateReview(TRIP_ID, req(4, null), EDITOR).getRating()).isEqualTo((byte) 4);
    }

    @Test
    @DisplayName("TC-REV-013: Người chỉ xem (VIEWER) hoặc người ngoài đánh giá → 403; chuyến đi không tồn tại → 404")
    void viewerAndStranger_areForbidden() {
        assertThatThrownBy(() -> service.addOrUpdateReview(TRIP_ID, req(5, null), "viewer@test.com"))
                .isInstanceOf(TripAccessException.class).extracting("status").isEqualTo(HttpStatus.FORBIDDEN);
        assertThatThrownBy(() -> service.addOrUpdateReview(TRIP_ID, req(5, null), "stranger@test.com"))
                .isInstanceOf(TripAccessException.class).extracting("status").isEqualTo(HttpStatus.FORBIDDEN);
        when(tripRepository.findById(404L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.addOrUpdateReview(404L, req(5, null), EDITOR))
                .isInstanceOf(TripAccessException.class).extracting("status").isEqualTo(HttpStatus.NOT_FOUND);
        verify(tripReviewRepository, never()).saveAndFlush(any());
    }

    @Test
    @DisplayName("TC-REV-014: Số sao 0, 6 hoặc thiếu → từ chối; nhận xét 1.000 ký tự được, 1.001 ký tự bị từ chối")
    void ratingAndCommentBoundaries() throws Exception {
        for (Integer bad : new Integer[]{0, 6, null}) {
            assertThatThrownBy(() -> service.addOrUpdateReview(TRIP_ID, req(bad, null), EDITOR))
                    .hasMessage("Vui lòng chọn số sao từ 1 đến 5");
        }
        assertThat(service.addOrUpdateReview(TRIP_ID, req(3, "a".repeat(1000)), EDITOR).getComment()).hasSize(1000);
        assertThatThrownBy(() -> service.addOrUpdateReview(TRIP_ID, req(3, "a".repeat(1001)), EDITOR))
                .hasMessage("Nhận xét dài tối đa 1000 ký tự");
    }

    @Test
    @DisplayName("TC-REV-015: Đánh giá lại → sửa đánh giá cũ (cùng id); nhận xét chỉ có khoảng trắng lưu thành rỗng")
    void secondReview_updatesExisting() throws Exception {
        TripReview old = new TripReview();
        old.setId(30L);
        old.setTrip(trip);
        old.setUser(editor);
        old.setRating((byte) 2);
        when(tripReviewRepository.findByTripIdAndUserId(TRIP_ID, 2L)).thenReturn(Optional.of(old));
        ReviewResponse res = service.addOrUpdateReview(TRIP_ID, req(5, "   "), EDITOR);
        assertThat(res.getId()).isEqualTo(30L);
        assertThat(res.getRating()).isEqualTo((byte) 5);
        assertThat(res.getComment()).isNull();
    }

    @Test
    @DisplayName("TC-REV-016 (đơn vị): Người không xem được chuyến đi xem đánh giá → 404; xem được thì size 100 → 20")
    void reviewsFollowTripVisibility() {
        when(tripService.canView(any(Trip.class), any())).thenReturn(false);
        assertThatThrownBy(() -> service.getReviewsByTrip(TRIP_ID, "stranger@test.com", 0, 5))
                .isInstanceOf(TripAccessException.class).extracting("status").isEqualTo(HttpStatus.NOT_FOUND);
        verify(tripReviewRepository, never()).findByTripIdWithUser(anyLong(), any());

        when(tripService.canView(any(Trip.class), any())).thenReturn(true);
        when(tripReviewRepository.findByTripIdWithUser(anyLong(), any()))
                .thenAnswer(inv -> new org.springframework.data.domain.PageImpl<TripReview>(List.of(), inv.getArgument(1), 0));
        assertThat(service.getReviewsByTrip(TRIP_ID, null, 0, 100).getSize()).isEqualTo(20);
    }
}
