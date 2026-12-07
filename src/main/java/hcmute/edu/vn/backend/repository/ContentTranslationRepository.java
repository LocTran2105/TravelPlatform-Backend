package hcmute.edu.vn.backend.repository;

import hcmute.edu.vn.backend.entity.ContentTranslation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface ContentTranslationRepository extends JpaRepository<ContentTranslation, Long> {

    Optional<ContentTranslation> findByContentTypeAndContentIdAndTargetLang(String contentType, Long contentId,
                                                                            String targetLang);
}
