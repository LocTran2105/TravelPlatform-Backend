package hcmute.edu.vn.backend.repository;

import hcmute.edu.vn.backend.entity.ModeratorApplication;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface ModeratorApplicationRepository extends JpaRepository<ModeratorApplication, Long> {

    Optional<ModeratorApplication> findByRecruitment_IdAndUser_Id(Long recruitmentId, Long userId);

    long countByStatus(String status);

    long countByRecruitment_Id(Long recruitmentId);

    /** Đơn của một bài tuyển (status = null: mọi trạng thái), nộp gần nhất trước. */
    @Query("""
            SELECT a FROM ModeratorApplication a
            JOIN FETCH a.user
            LEFT JOIN FETCH a.reviewedBy
            WHERE a.recruitment.id = :recruitmentId
              AND (:status IS NULL OR a.status = :status)
            ORDER BY a.submittedAt DESC, a.id DESC
            """)
    List<ModeratorApplication> findForAdmin(@Param("recruitmentId") Long recruitmentId,
                                            @Param("status") String status);

    /** [recruitmentId, status, số đơn] cho nhiều bài tuyển. */
    @Query("""
            SELECT a.recruitment.id, a.status, COUNT(a) FROM ModeratorApplication a
            WHERE a.recruitment.id IN :ids
            GROUP BY a.recruitment.id, a.status
            """)
    List<Object[]> countByRecruitmentAndStatus(@Param("ids") Collection<Long> ids);

    /** Khóa dòng khi duyệt / từ chối: hai quản trị viên cùng xử lý một đơn thì chỉ một lần thành công. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM ModeratorApplication a WHERE a.id = :id")
    Optional<ModeratorApplication> findByIdForUpdate(@Param("id") Long id);
}
