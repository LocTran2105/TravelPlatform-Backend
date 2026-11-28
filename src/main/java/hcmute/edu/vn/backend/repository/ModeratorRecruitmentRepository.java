package hcmute.edu.vn.backend.repository;

import hcmute.edu.vn.backend.entity.ModeratorRecruitment;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface ModeratorRecruitmentRepository extends JpaRepository<ModeratorRecruitment, Long> {

    /** Quản trị viên: mọi bài tuyển, mới nhất trước. */
    @Query("SELECT r FROM ModeratorRecruitment r LEFT JOIN FETCH r.createdBy ORDER BY r.id DESC")
    List<ModeratorRecruitment> findAllForAdmin();

    /** Người dùng: bài đang đăng / đã đóng, mới đăng trước. */
    @Query("""
            SELECT r FROM ModeratorRecruitment r
            WHERE r.status IN :statuses
            ORDER BY r.publishedAt DESC, r.id DESC
            """)
    List<ModeratorRecruitment> findPublic(@Param("statuses") Collection<String> statuses);

    /** Bài ưu tiên mới nhất đang nhận đơn (cho banner). */
    @Query("""
            SELECT r FROM ModeratorRecruitment r
            WHERE r.status = 'PUBLISHED'
              AND r.featured = true
              AND (r.deadline IS NULL OR r.deadline > :now)
            ORDER BY r.featuredAt DESC, r.id DESC
            """)
    List<ModeratorRecruitment> findFeaturedOpen(@Param("now") LocalDateTime now, Pageable pageable);

    /** Khóa dòng khi đổi trạng thái: hai quản trị viên cùng bấm "Đăng" không gửi thông báo hai lần. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM ModeratorRecruitment r WHERE r.id = :id")
    Optional<ModeratorRecruitment> findByIdForUpdate(@Param("id") Long id);
}
