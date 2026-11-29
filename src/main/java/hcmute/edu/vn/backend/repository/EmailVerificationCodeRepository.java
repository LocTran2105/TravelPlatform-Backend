package hcmute.edu.vn.backend.repository;

import hcmute.edu.vn.backend.entity.EmailVerificationCode;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface EmailVerificationCodeRepository extends JpaRepository<EmailVerificationCode, Long> {

    Optional<EmailVerificationCode> findByUserIdAndPurpose(Long userId, String purpose);
}
