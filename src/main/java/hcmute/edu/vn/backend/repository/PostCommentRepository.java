package hcmute.edu.vn.backend.repository;

import hcmute.edu.vn.backend.entity.PostComment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;

@Repository
public interface PostCommentRepository extends JpaRepository<PostComment, Long> {

    // Lấy tất cả bình luận của 1 Post, sắp xếp cũ nhất lên đầu
    List<PostComment> findByPostIdOrderByCreatedAtAsc(Long postId);

    /** Khung của cây bình luận, cũ trước: [id, parentId, status]. Đủ để phân trang mà chưa tải nội dung. */
    @Query("""
            SELECT c.id, c.parentId, c.status
            FROM PostComment c
            WHERE c.post.id = :postId
            ORDER BY c.createdAt ASC, c.id ASC
            """)
    List<Object[]> findTreeByPostId(@Param("postId") Long postId);

    /** Nội dung + tác giả của các bình luận trong một trang (1 câu SQL). */
    @Query("SELECT c FROM PostComment c JOIN FETCH c.user WHERE c.id IN :ids")
    List<PostComment> findAllWithUserByIdIn(@Param("ids") Collection<Long> ids);

    long countByPostId(Long postId);
}