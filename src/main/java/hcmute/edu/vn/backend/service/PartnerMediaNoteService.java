package hcmute.edu.vn.backend.service;

import hcmute.edu.vn.backend.dto.BusinessMediaRequest;
import hcmute.edu.vn.backend.dto.BusinessNoteRequest;
import hcmute.edu.vn.backend.entity.PartnerBusiness;
import hcmute.edu.vn.backend.entity.PartnerBusinessMedia;
import hcmute.edu.vn.backend.entity.PartnerBusinessNote;
import hcmute.edu.vn.backend.repository.PartnerBusinessMediaRepository;
import hcmute.edu.vn.backend.repository.PartnerBusinessNoteRepository;
import hcmute.edu.vn.backend.repository.PartnerBusinessRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class PartnerMediaNoteService {

    private static final Set<String> MEDIA_TYPES = Set.of("IMAGE", "VIDEO");

    private final PartnerBusinessRepository businessRepository;
    private final PartnerBusinessMediaRepository mediaRepository;
    private final PartnerBusinessNoteRepository noteRepository;
    private final PartnerAccessService accessService;
    private final PartnerAuditService auditService;

    @Transactional(readOnly = true)
    public List<PartnerBusinessMedia> listMedia(Long businessId, String email) {
        requireOwnedBusiness(businessId, email);
        return mediaRepository.findByBusiness_IdOrderBySortOrderAscIdAsc(businessId);
    }

    @Transactional
    public PartnerBusinessMedia addMedia(
            Long businessId,
            BusinessMediaRequest request,
            String email
    ) {
        PartnerBusiness business = prepareBusinessForChange(businessId, email);
        validateMediaRequest(request);

        if (Boolean.TRUE.equals(request.getCover())) {
            List<PartnerBusinessMedia> currentMedia = mediaRepository
                    .findByBusiness_IdOrderBySortOrderAscIdAsc(businessId);

            currentMedia.forEach(media -> media.setCover(false));
            mediaRepository.saveAll(currentMedia);
        }

        PartnerBusinessMedia media = new PartnerBusinessMedia();
        media.setBusiness(business);
        media.setMediaType(normalizeMediaType(request.getMediaType()));
        media.setMediaUrl(request.getMediaUrl().trim());
        media.setThumbnailUrl(trimToNull(request.getThumbnailUrl()));
        media.setCaption(trimToNull(request.getCaption()));
        media.setCover(Boolean.TRUE.equals(request.getCover()));
        media.setSortOrder(request.getSortOrder() == null ? 0 : request.getSortOrder());
        // Đối tác đã được duyệt: ảnh hiện ngay. Ảnh của hồ sơ chưa duyệt chờ Admin duyệt cùng hồ sơ.
        if (PartnerChangePolicy.isApproved(business)) {
            media.setModerationStatus("APPROVED");
        }

        PartnerBusinessMedia saved = mediaRepository.save(media);

        auditService.log(
                email,
                businessId,
                "CREATE",
                "MEDIA",
                saved.getId(),
                null,
                saved.getMediaUrl()
        );

        return saved;
    }

    @Transactional
    public void deleteMedia(Long businessId, Long mediaId, String email) {
        prepareBusinessForChange(businessId, email);

        PartnerBusinessMedia media = mediaRepository
                .findByIdAndBusiness_Id(mediaId, businessId)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Không tìm thấy media."
                ));

        String mediaUrl = media.getMediaUrl();
        mediaRepository.delete(media);

        auditService.log(
                email,
                businessId,
                "DELETE",
                "MEDIA",
                mediaId,
                mediaUrl,
                null
        );
    }

    @Transactional(readOnly = true)
    public List<PartnerBusinessNote> listNotes(Long businessId, String email) {
        requireOwnedBusiness(businessId, email);
        return noteRepository.findByBusiness_IdOrderByCreatedAtDesc(businessId);
    }

    @Transactional
    public PartnerBusinessNote saveNote(
            Long businessId,
            Long noteId,
            BusinessNoteRequest request,
            String email
    ) {
        PartnerBusiness business = prepareBusinessForChange(businessId, email);
        validateNoteRequest(request);

        PartnerBusinessNote note;
        if (noteId == null) {
            note = new PartnerBusinessNote();
        } else {
            note = noteRepository.findByIdAndBusiness_Id(noteId, businessId)
                    .orElseThrow(() -> new IllegalArgumentException(
                            "Không tìm thấy ghi chú."
                    ));
        }

        String oldTitle = note.getTitle();
        note.setBusiness(business);
        note.setTitle(request.getTitle().trim());
        note.setContent(request.getContent().trim());
        note.setNoteType(request.getNoteType() == null
                || request.getNoteType().isBlank()
                ? "TRAVEL_TIP"
                : request.getNoteType().trim().toUpperCase(Locale.ROOT));
        note.setActive(request.getActive() == null || request.getActive());

        PartnerBusinessNote saved = noteRepository.save(note);

        auditService.log(
                email,
                businessId,
                noteId == null ? "CREATE" : "UPDATE",
                "BUSINESS_NOTE",
                saved.getId(),
                oldTitle,
                saved.getTitle()
        );

        return saved;
    }

    @Transactional
    public void deleteNote(Long businessId, Long noteId, String email) {
        prepareBusinessForChange(businessId, email);

        PartnerBusinessNote note = noteRepository
                .findByIdAndBusiness_Id(noteId, businessId)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Không tìm thấy ghi chú."
                ));

        note.setActive(false);
        noteRepository.save(note);

        auditService.log(
                email,
                businessId,
                "DEACTIVATE",
                "BUSINESS_NOTE",
                noteId,
                note.getTitle(),
                null
        );
    }

    private PartnerBusiness requireOwnedBusiness(Long businessId, String email) {
        accessService.requireApprovedPartner(email);

        return businessRepository
                .findByIdAndPartner_User_EmailAndDeletedAtIsNull(businessId, email)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Không tìm thấy cơ sở kinh doanh hoặc bạn không có quyền quản lý."
                ));
    }

    /**
     * Hồ sơ đang chờ duyệt là bản chụp đã gửi nên khóa chỉnh sửa. Địa điểm đã duyệt thì ảnh và ghi chú
     * cập nhật ngay, không cần duyệt lại (xem {@link PartnerChangePolicy}).
     */
    private PartnerBusiness prepareBusinessForChange(Long businessId, String email) {
        PartnerBusiness business = requireOwnedBusiness(businessId, email);
        PartnerChangePolicy.ensureNotPendingReview(business,
                "Địa điểm đang chờ Admin xét duyệt. Không thể chỉnh sửa cho đến khi có kết quả.");
        PartnerChangePolicy.applyMinorChange(business);
        return businessRepository.save(business);
    }

    private void validateMediaRequest(BusinessMediaRequest request) {
        if (request == null || request.getMediaUrl() == null
                || request.getMediaUrl().isBlank()) {
            throw new IllegalArgumentException(
                    "Đường dẫn media không được để trống."
            );
        }

        normalizeMediaType(request.getMediaType());
        // Giới hạn theo độ dài cột DB: báo lỗi nhập liệu thay vì để DB từ chối (lỗi 500).
        requireMaxLength(request.getMediaUrl(), 1000, "Đường dẫn media");
        requireMaxLength(request.getThumbnailUrl(), 1000, "Đường dẫn ảnh thu nhỏ");
        requireMaxLength(request.getCaption(), 500, "Chú thích media");

        if (request.getSortOrder() != null && request.getSortOrder() < 0) {
            throw new IllegalArgumentException(
                    "Thứ tự media không được âm."
            );
        }
    }

    private String normalizeMediaType(String mediaType) {
        String normalized = mediaType == null || mediaType.isBlank()
                ? "IMAGE"
                : mediaType.trim().toUpperCase(Locale.ROOT);

        if (!MEDIA_TYPES.contains(normalized)) {
            throw new IllegalArgumentException(
                    "mediaType chỉ nhận IMAGE hoặc VIDEO."
            );
        }

        return normalized;
    }

    private void validateNoteRequest(BusinessNoteRequest request) {
        if (request == null
                || request.getTitle() == null
                || request.getTitle().isBlank()
                || request.getContent() == null
                || request.getContent().isBlank()) {
            throw new IllegalArgumentException(
                    "Tiêu đề và nội dung ghi chú không được để trống."
            );
        }
        requireMaxLength(request.getTitle(), 255, "Tiêu đề ghi chú");
        requireMaxLength(request.getNoteType(), 40, "Loại ghi chú");
    }

    private static void requireMaxLength(String value, int max, String label) {
        if (value != null && value.trim().length() > max) {
            throw new IllegalArgumentException(label + " không được vượt quá " + max + " ký tự.");
        }
    }

    private String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
