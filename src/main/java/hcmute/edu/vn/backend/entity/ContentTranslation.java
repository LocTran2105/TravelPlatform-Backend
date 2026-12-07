package hcmute.edu.vn.backend.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

/** Bản dịch do AI tạo cho caption bài viết hoặc bình luận (một dòng cho mỗi nội dung + ngôn ngữ đích). */
@Entity
@Table(name = "content_translations",
        uniqueConstraints = @UniqueConstraint(name = "uq_content_translation",
                columnNames = {"content_type", "content_id", "target_lang"}))
@Getter
@Setter
public class ContentTranslation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** POST hoặc COMMENT. */
    @Column(name = "content_type", nullable = false, length = 20)
    private String contentType;

    @Column(name = "content_id", nullable = false)
    private Long contentId;

    @Column(name = "target_lang", nullable = false, length = 5)
    private String targetLang;

    /** SHA-256 nội dung gốc lúc dịch: khác với nội dung hiện tại thì phải dịch lại. */
    @Column(name = "source_hash", nullable = false, length = 64)
    private String sourceHash;

    @Column(name = "source_lang", length = 10)
    private String sourceLang;

    @Column(name = "translated_text", nullable = false, columnDefinition = "TEXT")
    private String translatedText;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;
}
