package hcmute.edu.vn.backend.service;

import com.cloudinary.Cloudinary;
import com.cloudinary.utils.ObjectUtils;
import hcmute.edu.vn.backend.dto.PlaceReviewPageResponse;
import hcmute.edu.vn.backend.dto.PlaceReviewResponse;
import hcmute.edu.vn.backend.dto.ReviewMediaDto;
import hcmute.edu.vn.backend.entity.PlaceReview;
import hcmute.edu.vn.backend.entity.PlaceReviewMedia;
import hcmute.edu.vn.backend.entity.User;
import hcmute.edu.vn.backend.entity.UserLike;
import hcmute.edu.vn.backend.repository.PlaceReviewMediaRepository;
import hcmute.edu.vn.backend.repository.PlaceReviewRepository;
import hcmute.edu.vn.backend.repository.UserLikeRepository;
import hcmute.edu.vn.backend.repository.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;

@Service
public class PlaceReviewService {

    // Giới hạn đính kèm cho mỗi đánh giá (đổi ở đây nếu cần; frontend cũng có hằng số tương ứng)
    private static final int MAX_FILES = 5;
    private static final int MAX_CONTENT = 2000;
    private static final int MAX_PAGE_SIZE = 30;

    @Autowired private PlaceReviewRepository placeReviewRepository;
    @Autowired private PlaceReviewMediaRepository placeReviewMediaRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private UserLikeRepository likeRepository;
    @Autowired private Cloudinary cloudinary;

    @Transactional(rollbackFor = Exception.class)
    public PlaceReview addOrUpdateReview(String locationName, Integer rating, String content, String email,
                                         List<MultipartFile> files) throws Exception {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new Exception("Không tìm thấy người dùng"));

        if (locationName == null || locationName.isBlank() || locationName.length() > 255) {
            throw new Exception("Thiếu tên địa điểm hoặc tên quá dài");
        }
        if (rating == null || rating < 1 || rating > 5) {
            throw new Exception("Số sao phải từ 1 đến 5");
        }
        if (content != null && content.length() > MAX_CONTENT) {
            throw new Exception("Nội dung đánh giá dài tối đa " + MAX_CONTENT + " ký tự");
        }

        // 0. Đánh giá đã bị kiểm duyệt viên ẩn thì không sửa / đăng lại (kiểm tra TRƯỚC khi upload file)
        Optional<PlaceReview> existingReview = placeReviewRepository.findByLocationNameAndUserId(locationName, user.getId());
        if (existingReview.isPresent() && "HIDDEN".equals(existingReview.get().getStatus())) {
            throw new Exception("Đánh giá của bạn tại địa điểm này đã bị kiểm duyệt viên ẩn nên không thể chỉnh sửa hoặc đăng lại.");
        }

        // 1. Kiểm tra + upload file TRƯỚC khi ghi DB: nếu lỗi thì không có gì bị lưu dở
        List<MultipartFile> validFiles = files == null ? List.of()
                : files.stream().filter(f -> f != null && !f.isEmpty()).toList();
        validateFiles(validFiles);
        List<PlaceReviewMedia> uploaded = new ArrayList<>();
        for (MultipartFile file : validFiles) {
            uploaded.add(uploadToCloudinary(file));
        }

        // 2. Đã đánh giá địa điểm này chưa (existingReview ở bước 0)
        PlaceReview review;

        if (existingReview.isPresent()) {
            // Đã có -> Bỏ đánh giá cũ đi (Ghi đè nội dung & số sao mới)
            review = existingReview.get();
            review.setRating(rating);
            review.setContent(content);
        } else {
            // Chưa có -> Tạo mới hoàn toàn
            review = new PlaceReview();
            review.setUser(user);
            review.setLocationName(locationName);
            review.setRating(rating);
            review.setContent(content);
        }

        PlaceReview saved = placeReviewRepository.save(review);

        // 3. Có file mới -> thay toàn bộ media cũ của đánh giá này; không có file -> giữ nguyên media cũ
        if (!uploaded.isEmpty()) {
            placeReviewMediaRepository.deleteByReviewId(saved.getId());
            for (PlaceReviewMedia media : uploaded) {
                media.setReview(saved);
            }
            placeReviewMediaRepository.saveAll(uploaded);
        }

        return saved;
    }

    /** Một trang đánh giá (mới nhất trước) kèm thống kê sao của toàn bộ đánh giá đang hiển thị. */
    @Transactional(readOnly = true)
    public PlaceReviewPageResponse getReviews(String locationName, String email, int page, int size) {
        User currentUser = email != null ? userRepository.findByEmail(email).orElse(null) : null;
        int pageNumber = Math.max(0, page);
        int pageSize = Math.max(1, Math.min(size, MAX_PAGE_SIZE));
        List<PlaceReview> reviews = placeReviewRepository.findPublishedPage(locationName, PageRequest.of(pageNumber, pageSize));

        Map<Integer, Long> distribution = new TreeMap<>();
        for (int star = 1; star <= 5; star++) distribution.put(star, 0L);
        long total = 0;
        long sum = 0;
        for (Object[] row : placeReviewRepository.countByRating(locationName)) {
            int star = ((Number) row[0]).intValue();
            long count = ((Number) row[1]).longValue();
            distribution.merge(star, count, Long::sum);
            total += count;
            sum += star * count;
        }

        // Media, lượt thích của cả trang: mỗi thứ một câu SQL
        Map<Long, List<ReviewMediaDto>> mediaByReview = new HashMap<>();
        Map<Long, Long> likes = new HashMap<>();
        Set<Long> liked = new HashSet<>();
        if (!reviews.isEmpty()) {
            List<Long> ids = reviews.stream().map(PlaceReview::getId).toList();
            for (PlaceReviewMedia m : placeReviewMediaRepository.findByReviewIdInOrderByIdAsc(ids)) {
                mediaByReview
                        .computeIfAbsent(m.getReview().getId(), k -> new ArrayList<>())
                        .add(new ReviewMediaDto(m.getUrl(), m.getType()));
            }
            for (Object[] row : likeRepository.countByTargets("REVIEW", ids)) {
                likes.put((Long) row[0], (Long) row[1]);
            }
            if (currentUser != null) {
                liked.addAll(likeRepository.findLikedTargetIds(currentUser.getId(), "REVIEW", ids));
            }
        }

        List<PlaceReviewResponse> items = reviews.stream().map(r -> {
            PlaceReviewResponse dto = new PlaceReviewResponse();
            dto.setId(r.getId());
            dto.setAuthorName(r.getUser().getFullName());
            dto.setAuthorAvatar(r.getUser().getAvatar());
            dto.setContent(r.getContent());
            dto.setRating(r.getRating());
            dto.setCreatedAt(r.getCreatedAt());
            dto.setMedia(mediaByReview.getOrDefault(r.getId(), List.of()));
            dto.setLikesCount(likes.getOrDefault(r.getId(), 0L));
            dto.setLikedByMe(liked.contains(r.getId()));
            return dto;
        }).toList();

        double average = total == 0 ? 0 : Math.round(sum * 10.0 / total) / 10.0;
        boolean hasMore = (long) (pageNumber + 1) * pageSize < total;
        return new PlaceReviewPageResponse(items, hasMore, total, average, distribution);
    }

    @Transactional
    public String toggleLike(Long reviewId, String email) throws Exception {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new Exception("Không tìm thấy người dùng"));

        Optional<UserLike> existingLike = likeRepository.findByUserIdAndTargetTypeAndTargetId(user.getId(), "REVIEW", reviewId);

        if (existingLike.isPresent()) {
            likeRepository.delete(existingLike.get());
            return "UNLIKED";
        } else {
            // Chỉ cho thả tim đánh giá đang hiển thị (bỏ tim thì luôn được)
            boolean visible = placeReviewRepository.findById(reviewId)
                    .map(r -> "PUBLISHED".equals(r.getStatus()))
                    .orElse(false);
            if (!visible) {
                throw new Exception("Không tìm thấy đánh giá");
            }
            UserLike newLike = new UserLike();
            newLike.setUser(user);
            newLike.setTargetType("REVIEW");
            newLike.setTargetId(reviewId);
            likeRepository.save(newLike);
            return "LIKED";
        }
    }

    // ================= HỖ TRỢ ẢNH / VIDEO =================

    private void validateFiles(List<MultipartFile> files) throws Exception {
        if (files.size() > MAX_FILES) {
            throw new Exception("Mỗi đánh giá chỉ được đính kèm tối đa " + MAX_FILES + " tệp");
        }
        for (MultipartFile f : files) {
            try {
                MediaFileValidator.check(f); // nội dung thật + dung lượng (ảnh 10MB, video 50MB)
            } catch (IllegalArgumentException e) {
                throw new Exception("\"" + f.getOriginalFilename() + "\": " + e.getMessage());
            }
        }
    }

    /** Upload 1 file lên Cloudinary (tự nhận ảnh/video), trả về entity chưa gắn review. */
    private PlaceReviewMedia uploadToCloudinary(MultipartFile file) throws Exception {
        Map<?, ?> result = cloudinary.uploader().upload(
                file.getBytes(),
                ObjectUtils.asMap("resource_type", "auto", "folder", "place-reviews")
        );
        PlaceReviewMedia media = new PlaceReviewMedia();
        media.setUrl((String) result.get("secure_url"));
        media.setType("video".equals(result.get("resource_type")) ? "VIDEO" : "IMAGE");
        return media;
    }
}