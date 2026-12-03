package hcmute.edu.vn.backend.repository;

import hcmute.edu.vn.backend.entity.PartnerSubmission;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface PartnerSubmissionRepository extends JpaRepository<PartnerSubmission, Long> {

    List<PartnerSubmission> findByBusiness_IdOrderBySubmittedAtDesc(Long businessId);

    /** Danh sách cho Admin, nạp sẵn doanh nghiệp + người gửi + người duyệt. status = null: mọi trạng thái. */
    @EntityGraph(attributePaths = {"business", "submittedBy", "reviewedBy"})
    @Query("SELECT s FROM PartnerSubmission s WHERE (:status IS NULL OR s.status = :status)")
    Page<PartnerSubmission> findForAdmin(@Param("status") String status, Pageable pageable);

    boolean existsByBusiness_IdAndStatus(Long businessId, String status);

    long countByBusiness_Partner_IdAndStatus(Long partnerId, String status);

    long countByStatus(String status);

    /** Read-only lookup for map candidate search; intentionally does not take a PESSIMISTIC lock. */
    @Query("""
            SELECT submission
            FROM PartnerSubmission submission
            JOIN FETCH submission.business
            WHERE submission.id = :submissionId
            """)
    Optional<PartnerSubmission> findByIdWithBusiness(@Param("submissionId") Long submissionId);

    /** Lock the submission while Admin approves/rejects it. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT submission
            FROM PartnerSubmission submission
            JOIN FETCH submission.business
            JOIN FETCH submission.submittedBy
            WHERE submission.id = :submissionId
            """)
    Optional<PartnerSubmission> findByIdForReview(@Param("submissionId") Long submissionId);
}
