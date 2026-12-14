package hcmute.edu.vn.backend.service;

import hcmute.edu.vn.backend.dto.CommentRequest;
import hcmute.edu.vn.backend.entity.Trip;
import hcmute.edu.vn.backend.entity.TripComment;
import hcmute.edu.vn.backend.entity.User;
import hcmute.edu.vn.backend.repository.TripCommentRepository;
import hcmute.edu.vn.backend.repository.TripRepository;
import hcmute.edu.vn.backend.repository.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Bình luận trên chuyến đi. Chỉ người xem được chuyến đi (theo quyền hiển thị của chuyến) mới đọc và viết bình luận;
 * chuyến không xem được trả 404 như chuyến không tồn tại để không lộ chuyến riêng tư.
 */
@Service
public class TripCommentService {

    static final int MAX_CONTENT = 1000;
    private static final String TRIP_NOT_FOUND = "Không tìm thấy chuyến đi";

    @Autowired
    private TripCommentRepository tripCommentRepository;
    @Autowired
    private TripRepository tripRepository;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    @Lazy
    private TripService tripService;

    public TripComment addComment(Long tripId, CommentRequest request, String userEmail) throws Exception {
        User user = userRepository.findByEmail(userEmail)
                .orElseThrow(() -> new Exception("Không tìm thấy người dùng"));
        Trip trip = requireViewableTrip(tripId, user);

        String content = request == null || request.getContent() == null ? "" : request.getContent().trim();
        if (content.isEmpty()) {
            throw new IllegalArgumentException("Nội dung bình luận không được để trống.");
        }
        if (content.length() > MAX_CONTENT) {
            throw new IllegalArgumentException("Bình luận tối đa " + MAX_CONTENT + " ký tự.");
        }

        TripComment comment = new TripComment();
        comment.setTrip(trip);
        comment.setUser(user);
        comment.setContent(content);

        // Có parentId: người dùng đang trả lời một bình luận khác của CÙNG chuyến đi.
        if (request.getParentId() != null) {
            TripComment parent = tripCommentRepository.findById(request.getParentId())
                    .orElseThrow(() -> new IllegalArgumentException("Bình luận gốc không tồn tại"));
            if (parent.getTrip() == null || !trip.getId().equals(parent.getTrip().getId())) {
                throw new IllegalArgumentException("Bình luận được trả lời không thuộc chuyến đi này.");
            }
            comment.setParentComment(parent);
        }

        return tripCommentRepository.save(comment);
    }

    /** Bình luận gốc (mới nhất trước); các trả lời nằm bên trong nhờ quan hệ @OneToMany. */
    public List<TripComment> getCommentsByTrip(Long tripId, String viewerEmail) {
        User viewer = viewerEmail == null ? null : userRepository.findByEmail(viewerEmail).orElse(null);
        requireViewableTrip(tripId, viewer);
        return tripCommentRepository.findByTripIdAndParentCommentIsNullOrderByCreatedAtDesc(tripId);
    }

    private Trip requireViewableTrip(Long tripId, User viewer) {
        Trip trip = tripRepository.findById(tripId)
                .orElseThrow(() -> new TripAccessException(HttpStatus.NOT_FOUND, TRIP_NOT_FOUND));
        if (!tripService.canView(trip, viewer)) {
            throw new TripAccessException(HttpStatus.NOT_FOUND, TRIP_NOT_FOUND);
        }
        return trip;
    }
}
