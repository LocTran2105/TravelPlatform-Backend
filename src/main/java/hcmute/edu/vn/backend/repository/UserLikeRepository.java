package hcmute.edu.vn.backend.repository;

import hcmute.edu.vn.backend.entity.UserLike;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface UserLikeRepository extends JpaRepository<UserLike, Long> {
    // Tìm lượt like để kiểm tra xem user đã like chưa (phục vụ chức năng Unlike)
    Optional<UserLike> findByUserIdAndTargetTypeAndTargetId(Long userId, String targetType, Long targetId);

    // Đếm tổng số lượt like của một bài viết/địa điểm
    long countByTargetTypeAndTargetId(String targetType, Long targetId);

    /** [targetId, số lượt thích] của nhiều mục trong một câu SQL. */
    @Query("SELECT l.targetId, COUNT(l) FROM UserLike l WHERE l.targetType = :type AND l.targetId IN :ids GROUP BY l.targetId")
    List<Object[]> countByTargets(@Param("type") String type, @Param("ids") Collection<Long> ids);

    /** Trong các mục này, mục nào người dùng đã thích. */
    @Query("SELECT l.targetId FROM UserLike l WHERE l.user.id = :userId AND l.targetType = :type AND l.targetId IN :ids")
    List<Long> findLikedTargetIds(@Param("userId") Long userId, @Param("type") String type, @Param("ids") Collection<Long> ids);

    // Kiểm tra xem User đã thích thực thể này chưa
    boolean existsByUserIdAndTargetTypeAndTargetId(Long userId, String targetType, Long targetId);
}