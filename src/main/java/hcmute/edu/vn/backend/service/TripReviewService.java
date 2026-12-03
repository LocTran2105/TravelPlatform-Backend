package hcmute.edu.vn.backend.service;

import hcmute.edu.vn.backend.dto.ReviewRequest;
import hcmute.edu.vn.backend.dto.ReviewResponse;
import hcmute.edu.vn.backend.entity.Trip;
import hcmute.edu.vn.backend.entity.TripReview;
import hcmute.edu.vn.backend.entity.User;
import hcmute.edu.vn.backend.repository.TripRepository;
import hcmute.edu.vn.backend.repository.TripReviewRepository;
import hcmute.edu.vn.backend.repository.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Đánh giá chuyến đi: thành viên đã tham gia (chủ chuyến đi, người chỉnh sửa) chấm 1–5 sao và nhận xét
 * SAU KHI chuyến đi kết thúc. Mỗi người một đánh giá (gửi lại = sửa). Ai xem được chuyến đi thì xem được đánh giá.
 */
@Service
public class TripReviewService {

    private static final int MAX_COMMENT = 1000;
    private static final int MAX_PAGE_SIZE = 20;
    /** Người chỉ xem không tính là đã tham gia chuyến đi. */
    private static final Set<String> REVIEWER_ROLES = Set.of("OWNER", "EDITOR", "MEMBER");

    @Autowired
    private TripReviewRepository tripReviewRepository;
    @Autowired
    private TripRepository tripRepository;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private TripAccessService accessService;
    @Autowired
    @Lazy
    private TripService tripService;

    @Transactional
    public ReviewResponse addOrUpdateReview(Long tripId, ReviewRequest request, String userEmail) throws Exception {
        Byte rating = request == null ? null : request.getRating();
        if (rating == null || rating < 1 || rating > 5) {
            throw new Exception("Vui lòng chọn số sao từ 1 đến 5");
        }
        String comment = request.getComment() == null ? null : request.getComment().trim();
        if (comment != null && comment.length() > MAX_COMMENT) {
            throw new Exception("Nhận xét dài tối đa " + MAX_COMMENT + " ký tự");
        }

        Trip trip = tripRepository.findById(tripId)
                .orElseThrow(() -> new TripAccessException(HttpStatus.NOT_FOUND, "Không tìm thấy chuyến đi"));
        String role = accessService.roleOf(trip, userEmail);
        if (role == null || !REVIEWER_ROLES.contains(role)) {
            throw new TripAccessException(HttpStatus.FORBIDDEN, "Chỉ thành viên tham gia chuyến đi mới được đánh giá.");
        }
        if (trip.getEndDate() == null || LocalDate.now().isBefore(trip.getEndDate())) {
            throw new Exception("Bạn có thể đánh giá khi chuyến đi đã kết thúc.");
        }

        User user = userRepository.findByEmail(userEmail)
                .orElseThrow(() -> new Exception("Không tìm thấy người dùng"));

        Optional<TripReview> existing = tripReviewRepository.findByTripIdAndUserId(tripId, user.getId());
        TripReview review = existing.orElseGet(() -> {
            TripReview r = new TripReview();
            r.setTrip(trip);
            r.setUser(user);
            return r;
        });
        review.setRating(rating);
        review.setComment(comment == null || comment.isEmpty() ? null : comment);
        TripReview saved = tripReviewRepository.saveAndFlush(review);

        // Tính lại số đánh giá + điểm trung bình từ dữ liệu thật (không cộng dồn để tránh lệch)
        List<Object[]> stats = tripReviewRepository.statsByTripId(tripId);
        Object[] row = stats.isEmpty() ? new Object[]{0L, null} : stats.get(0);
        long count = row[0] == null ? 0 : ((Number) row[0]).longValue();
        double avg = row[1] == null ? 0.0 : ((Number) row[1]).doubleValue();
        trip.setTotalReviews((int) count);
        trip.setAverageRating(Math.round(avg * 10.0) / 10.0);
        tripRepository.save(trip);

        return toResponse(saved, user);
    }

    /** Danh sách đánh giá (mới nhất trước), chỉ khi người xem được phép xem chuyến đi. */
    @Transactional(readOnly = true)
    public Page<ReviewResponse> getReviewsByTrip(Long tripId, String viewerEmail, int page, int size) {
        Trip trip = tripRepository.findById(tripId)
                .orElseThrow(() -> new TripAccessException(HttpStatus.NOT_FOUND, "Không tìm thấy chuyến đi"));
        User viewer = viewerEmail == null ? null : userRepository.findByEmail(viewerEmail).orElse(null);
        if (!tripService.canView(trip, viewer)) {
            throw new TripAccessException(HttpStatus.NOT_FOUND, "Không tìm thấy chuyến đi");
        }
        int p = Math.max(0, page);
        int s = Math.max(1, Math.min(size, MAX_PAGE_SIZE));
        return tripReviewRepository.findByTripIdWithUser(tripId, PageRequest.of(p, s))
                .map(review -> toResponse(review, review.getUser()));
    }

    private static ReviewResponse toResponse(TripReview review, User user) {
        return new ReviewResponse(
                review.getId(),
                user.getId(),
                user.getFullName(),
                user.getAvatar(),
                review.getRating(),
                review.getComment(),
                review.getCreatedAt() != null ? review.getCreatedAt() : LocalDateTime.now()
        );
    }
}
