package hcmute.edu.vn.backend.repository;

import hcmute.edu.vn.backend.entity.TripReview;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface TripReviewRepository extends JpaRepository<TripReview, Long> {
    // Lấy tất cả đánh giá của một chuyến đi
    List<TripReview> findByTripId(Long tripId);

    // Kiểm tra xem user này đã đánh giá chuyến đi này chưa (để chặn spam)
    Optional<TripReview> findByTripIdAndUserId(Long tripId, Long userId);

    @Query("SELECT r FROM TripReview r JOIN FETCH r.user WHERE r.trip.id = :tripId ORDER BY r.createdAt DESC")
    Page<TripReview> findByTripIdWithUser(@Param("tripId") Long tripId, Pageable pageable);

    /** [số đánh giá, điểm trung bình] của một chuyến đi. */
    @Query("SELECT COUNT(r), AVG(r.rating) FROM TripReview r WHERE r.trip.id = :tripId")
    List<Object[]> statsByTripId(@Param("tripId") Long tripId);
}