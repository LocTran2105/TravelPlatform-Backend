package hcmute.edu.vn.backend.service;

import hcmute.edu.vn.backend.dto.CommentPageResponse;
import hcmute.edu.vn.backend.dto.CommentRequest;
import hcmute.edu.vn.backend.dto.CommentResponse;
import hcmute.edu.vn.backend.entity.Post;
import hcmute.edu.vn.backend.entity.PostComment;
import hcmute.edu.vn.backend.entity.User;
import hcmute.edu.vn.backend.repository.PostCommentRepository;
import hcmute.edu.vn.backend.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Set;

/**
 * Bình luận 2 cấp (như Facebook / Instagram): bình luận gốc + các trả lời.
 * Trả lời một trả lời vẫn được gắn vào bình luận GỐC (frontend tự thêm @tên).
 */
@Service
@RequiredArgsConstructor
public class CommentService {

    static final int MAX_CONTENT_LENGTH = 1000;

    /** Số bình luận gốc mỗi trang. */
    static final int DEFAULT_PAGE_SIZE = 10;
    static final int MAX_PAGE_SIZE = 100;

    private final PostCommentRepository postCommentRepository;
    private final UserRepository userRepository;
    private final PostAccessService postAccessService;
    private final NotificationEvents notificationEvents;

    // =====================================================================
    // THÊM
    // =====================================================================

    @Transactional
    public CommentResponse addComment(Long postId, CommentRequest request, String email) {
        User user = requireActiveUser(email);
        // 404 nếu bài không tồn tại, đã xóa, hoặc người này không có quyền xem.
        Post post = postAccessService.requireViewablePost(postId, user);
        if ("HIDDEN".equals(post.getModerationStatus())) {
            throw new IllegalStateException("Bài viết đã bị ẩn nên không thể bình luận.");
        }

        String content = validateContent(request.getContent());

        PostComment comment = new PostComment();
        comment.setPost(post);
        comment.setUser(user);
        comment.setContent(content);
        comment.setParentId(resolveParentId(request.getParentId(), post));

        PostComment saved = postCommentRepository.save(comment);
        // Báo cho chủ bài / người được trả lời (gửi sau khi commit, lỗi thông báo không ảnh hưởng bình luận).
        notificationEvents.onCommentCreated(saved.getId());
        return toResponse(saved, user, post.getUser().getId(), saved.getParentId());
    }

    // =====================================================================
    // SỬA
    // =====================================================================

    @Transactional
    public CommentResponse updateComment(Long commentId, CommentRequest request, String email) {
        User user = requireActiveUser(email);
        PostComment comment = requireComment(commentId);

        if (!comment.getUser().getId().equals(user.getId())) {
            throw new AccessDeniedException("Bạn chỉ có quyền sửa bình luận của chính mình.");
        }
        if (STATUS_DELETED.equals(comment.getStatus())) {
            throw new NoSuchElementException("Không tìm thấy bình luận.");
        }
        if ("HIDDEN".equals(comment.getStatus())) {
            throw new IllegalStateException("Bình luận đã bị kiểm duyệt viên ẩn nên không thể chỉnh sửa.");
        }
        // Bài đã xóa / không còn xem được thì không sửa nữa.
        Post post = postAccessService.requireViewablePost(comment.getPost().getId(), user);

        comment.setContent(validateContent(request.getContent()));
        PostComment updated = postCommentRepository.saveAndFlush(comment); // flush để lấy updatedAt mới
        return toResponse(updated, user, post.getUser().getId(), updated.getParentId());
    }

    // =====================================================================
    // XÓA
    // =====================================================================

    /**
     * Chủ bình luận HOẶC chủ bài viết được xóa.
     * Xóa bình luận gốc thì các trả lời bị xóa theo (FK ON DELETE CASCADE).
     */
    @Transactional
    public void deleteComment(Long commentId, String email) {
        User user = requireActiveUser(email);
        PostComment comment = requireComment(commentId);

        Post post = comment.getPost();
        if (!"PUBLISHED".equals(post.getStatus())) {
            throw new NoSuchElementException("Không tìm thấy bình luận.");
        }

        boolean isCommentOwner = comment.getUser().getId().equals(user.getId());
        boolean isPostOwner = post.getUser().getId().equals(user.getId());
        if (!isCommentOwner && !isPostOwner) {
            throw new AccessDeniedException("Bạn không có quyền xóa bình luận này.");
        }

        // Xóa mềm: bình luận biến mất khỏi bài nhưng vẫn còn để kiểm duyệt viên xem nếu đã bị báo cáo
        comment.setStatus(STATUS_DELETED);
        postCommentRepository.save(comment);
    }

    // =====================================================================
    // ĐỌC
    // =====================================================================

    /**
     * Một trang bình luận gốc kèm mọi trả lời của chúng, cũ trước mới sau. Trang đầu là các bình luận MỚI NHẤT;
     * before = nextBefore của trang trước để lấy phần cũ hơn.
     */
    @Transactional(readOnly = true)
    public CommentPageResponse getCommentsPage(Long postId, String currentUserEmail, Long before, Integer limit) {
        User viewer = findUserOrNull(currentUserEmail);
        Post post = postAccessService.requireViewablePost(postId, viewer);
        Long postOwnerId = post.getUser().getId();
        int pageSize = Math.max(1, Math.min(limit == null ? DEFAULT_PAGE_SIZE : limit, MAX_PAGE_SIZE));

        Map<Long, Long> parents = new LinkedHashMap<>(); // id -> parentId (null = gốc), cũ trước
        Set<Long> visible = new HashSet<>();
        for (Object[] row : postCommentRepository.findTreeByPostId(postId)) {
            parents.put((Long) row[0], (Long) row[1]);
            if (isVisible((String) row[2])) visible.add((Long) row[0]);
        }

        // Gốc bị ẩn / xóa thì cả nhánh trả lời cũng không hiện. Dữ liệu cũ lồng 3 cấp được gom về gốc.
        Map<Long, List<Long>> repliesByRoot = new LinkedHashMap<>();
        for (Long id : parents.keySet()) {
            if (resolveRootId(id, parents) == id && visible.contains(id)) repliesByRoot.put(id, new ArrayList<>());
        }
        long total = repliesByRoot.size();
        for (Long id : parents.keySet()) {
            long rootId = resolveRootId(id, parents);
            if (rootId == id || !visible.contains(id)) continue;
            List<Long> replies = repliesByRoot.get(rootId);
            if (replies != null) {
                replies.add(id);
                total++;
            }
        }

        List<Long> roots = repliesByRoot.keySet().stream().filter(id -> before == null || id < before).toList();
        int from = Math.max(0, roots.size() - pageSize);
        List<Long> page = roots.subList(from, roots.size());
        if (page.isEmpty()) return new CommentPageResponse(List.of(), false, null, total);

        Set<Long> ids = new HashSet<>(page);
        page.forEach(rootId -> ids.addAll(repliesByRoot.get(rootId)));
        Map<Long, PostComment> byId = new HashMap<>();
        for (PostComment comment : postCommentRepository.findAllWithUserByIdIn(ids)) {
            byId.put(comment.getId(), comment);
        }

        List<CommentResponse> items = new ArrayList<>();
        for (Long rootId : page) {
            CommentResponse root = toResponse(byId.get(rootId), viewer, postOwnerId, null);
            for (Long replyId : repliesByRoot.get(rootId)) {
                root.getReplies().add(toResponse(byId.get(replyId), viewer, postOwnerId, rootId));
            }
            items.add(root);
        }
        boolean hasMore = from > 0;
        return new CommentPageResponse(items, hasMore, hasMore ? page.get(0) : null, total);
    }

    // =====================================================================
    // HELPER
    // =====================================================================

    private static boolean isVisible(String status) {
        return !"HIDDEN".equals(status) && !STATUS_DELETED.equals(status);
    }

    /** Bình luận đã bị tác giả / chủ bài xóa (xóa mềm). */
    static final String STATUS_DELETED = "DELETED";

    private User findUserOrNull(String email) {
        if (email == null || email.isBlank()) return null;
        return userRepository.findByEmail(email).orElse(null);
    }

    private User requireActiveUser(String email) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy người dùng."));
        if (!"ACTIVE".equalsIgnoreCase(user.getStatus())) {
            throw new IllegalStateException("Tài khoản hiện không hoạt động.");
        }
        return user;
    }

    private PostComment requireComment(Long commentId) {
        return postCommentRepository.findById(commentId)
                .orElseThrow(() -> new NoSuchElementException("Không tìm thấy bình luận."));
    }

    private String validateContent(String raw) {
        String content = raw == null ? "" : raw.trim();
        if (content.isEmpty()) {
            throw new IllegalArgumentException("Nội dung bình luận không được để trống.");
        }
        if (content.length() > MAX_CONTENT_LENGTH) {
            throw new IllegalArgumentException(
                    "Bình luận tối đa " + MAX_CONTENT_LENGTH + " ký tự.");
        }
        return content;
    }

    /**
     * Kiểm tra bình luận cha có thật và thuộc CÙNG bài (trước đây gửi parentId
     * của bài khác vẫn được lưu). Nếu cha lại là một trả lời thì đổi sang gốc.
     */
    private Long resolveParentId(Long requestedParentId, Post post) {
        if (requestedParentId == null) {
            return null;
        }
        PostComment parent = postCommentRepository.findById(requestedParentId)
                .orElseThrow(() -> new IllegalArgumentException("Bình luận được trả lời không tồn tại."));
        if (!parent.getPost().getId().equals(post.getId())) {
            throw new IllegalArgumentException("Bình luận được trả lời không thuộc bài viết này.");
        }
        if ("HIDDEN".equals(parent.getStatus()) || STATUS_DELETED.equals(parent.getStatus())) {
            throw new IllegalArgumentException("Bình luận được trả lời không còn hiển thị.");
        }

        // Đi ngược lên bình luận gốc (dữ liệu cũ có thể đã lồng nhiều cấp).
        PostComment root = parent;
        for (int depth = 0; depth < 50 && root.getParentId() != null; depth++) {
            Long upId = root.getParentId();
            root = postCommentRepository.findById(upId).orElse(null);
            if (root == null) {
                return upId; // cha đã bị xóa -> giữ id cuối cùng còn biết
            }
        }
        return root.getId();
    }

    /** Đi ngược lên cha để tìm bình luận gốc (có chặn vòng lặp). parents: id -> parentId của cả bài. */
    static long resolveRootId(long id, Map<Long, Long> parents) {
        long current = id;
        for (int depth = 0; depth < 50; depth++) {
            Long parentId = parents.get(current);
            if (parentId == null || !parents.containsKey(parentId)) return current; // cha không còn -> coi như gốc
            current = parentId;
        }
        return current;
    }

    private CommentResponse toResponse(PostComment comment, User viewer, Long postOwnerId, Long displayParentId) {
        CommentResponse dto = new CommentResponse();
        dto.setId(comment.getId());
        dto.setContent(comment.getContent());
        dto.setParentId(displayParentId);
        dto.setCreatedAt(comment.getCreatedAt());

        User author = comment.getUser();
        dto.setAuthorName(author.getFullName());
        dto.setAuthorUsername(author.getUsername());
        dto.setAuthorAvatar(author.getAvatar());

        boolean mine = viewer != null && viewer.getId().equals(author.getId());
        dto.setMyComment(mine);
        dto.setCanDelete(mine || (viewer != null && viewer.getId().equals(postOwnerId)));
        dto.setEdited(isEdited(comment));
        return dto;
    }

    /** updated_at lệch created_at quá 2 giây -> coi là đã sửa. */
    private boolean isEdited(PostComment comment) {
        LocalDateTime created = comment.getCreatedAt();
        LocalDateTime updated = comment.getUpdatedAt();
        return created != null && updated != null
                && Duration.between(created, updated).getSeconds() >= 2;
    }
}
