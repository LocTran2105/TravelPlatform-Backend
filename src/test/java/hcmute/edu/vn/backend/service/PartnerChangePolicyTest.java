package hcmute.edu.vn.backend.service;

import hcmute.edu.vn.backend.dto.BusinessMediaRequest;
import hcmute.edu.vn.backend.dto.PartnerBusinessRequest;
import hcmute.edu.vn.backend.entity.PartnerBusiness;
import hcmute.edu.vn.backend.entity.PartnerBusinessMedia;
import hcmute.edu.vn.backend.repository.PartnerBusinessMediaRepository;
import hcmute.edu.vn.backend.repository.PartnerBusinessNoteRepository;
import hcmute.edu.vn.backend.repository.PartnerBusinessRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/** Đối tác đã duyệt tự cập nhật ảnh/mô tả mà không phải chờ Admin; đổi tên/địa chỉ/tọa độ thì duyệt lại. */
class PartnerChangePolicyTest {

    private static final String EMAIL = "partner@example.com";

    private PartnerBusinessRepository businesses;
    private PartnerBusinessMediaRepository media;
    private PartnerMediaNoteService mediaService;
    private PartnerBusinessService businessService;
    private PartnerBusiness business;

    @BeforeEach
    void setUp() {
        businesses = mock(PartnerBusinessRepository.class);
        media = mock(PartnerBusinessMediaRepository.class);
        PartnerAccessService access = mock(PartnerAccessService.class);
        PartnerAuditService audit = mock(PartnerAuditService.class);
        mediaService = new PartnerMediaNoteService(
                businesses, media, mock(PartnerBusinessNoteRepository.class), access, audit);
        businessService = new PartnerBusinessService(businesses, access, audit);

        business = new PartnerBusiness();
        business.setId(7L);
        business.setName("Lưng Chừng Coffee");
        business.setBusinessType("CAFE");
        business.setAddress("31/8 Đường 3/4");
        business.setWard("Phường Xuân Hương - Đà Lạt");
        business.setCity("Đà Lạt");
        business.setProvince("Lâm Đồng");
        business.setCountryCode("VN");
        business.setLatitude(new BigDecimal("11.9208530"));
        business.setLongitude(new BigDecimal("108.4471340"));
        business.setShortDescription("Quán giữa rừng thông");
        business.setVerificationStatus("APPROVED");
        business.setPublicationStatus("PUBLISHED");

        when(businesses.findByIdAndPartner_User_EmailAndDeletedAtIsNull(anyLong(), anyString()))
                .thenReturn(Optional.of(business));
        when(businesses.save(any(PartnerBusiness.class))).thenAnswer(inv -> inv.getArgument(0));
        when(media.save(any(PartnerBusinessMedia.class))).thenAnswer(inv -> {
            PartnerBusinessMedia saved = inv.getArgument(0);
            saved.setId(99L);
            return saved;
        });
        when(media.findByBusiness_IdOrderBySortOrderAscIdAsc(anyLong())).thenReturn(List.of());
    }

    private BusinessMediaRequest photo() {
        BusinessMediaRequest request = new BusinessMediaRequest();
        request.setMediaType("IMAGE");
        request.setMediaUrl("https://res.cloudinary.com/demo/image/upload/a.jpg");
        return request;
    }

    private PartnerBusinessRequest sameAsCurrent() {
        PartnerBusinessRequest request = new PartnerBusinessRequest();
        request.setName(business.getName());
        request.setBusinessType("cafe");
        request.setAddress(business.getAddress());
        request.setWard(business.getWard());
        request.setCity(business.getCity());
        request.setProvince(business.getProvince());
        request.setDistrict("");
        request.setCountryCode("vn");
        // Gửi lên nhiều chữ số hơn CSDL lưu (7 số): làm tròn ra cùng vị trí, không tính là đổi.
        request.setLatitude(new BigDecimal("11.92085300004"));
        request.setLongitude(new BigDecimal("108.447134"));
        request.setShortDescription(business.getShortDescription());
        return request;
    }

    @Test
    @DisplayName("Đối tác đã duyệt thêm ảnh: địa điểm vẫn công khai, ảnh hiện ngay")
    void approvedBusiness_addPhoto_staysPublished() {
        PartnerBusinessMedia saved = mediaService.addMedia(7L, photo(), EMAIL);

        assertEquals("APPROVED", business.getVerificationStatus());
        assertEquals("PUBLISHED", business.getPublicationStatus());
        assertEquals("APPROVED", saved.getModerationStatus());
    }

    @Test
    @DisplayName("Địa điểm còn nháp thêm ảnh: vẫn ở bản nháp, ảnh chờ duyệt cùng hồ sơ")
    void draftBusiness_addPhoto_staysDraftAndPhotoPending() {
        business.setVerificationStatus("DRAFT");
        business.setPublicationStatus("DRAFT");

        PartnerBusinessMedia saved = mediaService.addMedia(7L, photo(), EMAIL);

        assertEquals("DRAFT", business.getVerificationStatus());
        assertEquals("PENDING", saved.getModerationStatus());
    }

    @Test
    @DisplayName("Hồ sơ đang chờ duyệt: không cho thêm ảnh")
    void pendingReview_addPhoto_rejected() {
        business.setVerificationStatus("PENDING_REVIEW");

        assertThrows(IllegalStateException.class, () -> mediaService.addMedia(7L, photo(), EMAIL));
        verify(media, never()).save(any());
    }

    @Test
    @DisplayName("Đối tác đã duyệt xóa ảnh: địa điểm vẫn công khai")
    void approvedBusiness_deletePhoto_staysPublished() {
        PartnerBusinessMedia existing = new PartnerBusinessMedia();
        existing.setId(5L);
        existing.setMediaUrl("https://res.cloudinary.com/demo/image/upload/b.jpg");
        when(media.findByIdAndBusiness_Id(5L, 7L)).thenReturn(Optional.of(existing));

        mediaService.deleteMedia(7L, 5L, EMAIL);

        assertEquals("PUBLISHED", business.getPublicationStatus());
    }

    @Test
    @DisplayName("Đối tác đã duyệt sửa mô tả, giá: không cần duyệt lại")
    void approvedBusiness_editDescription_staysPublished() {
        PartnerBusinessRequest request = sameAsCurrent();
        request.setShortDescription("Có thêm món bánh mới");
        request.setPhoneNumber("0972 850 852");
        request.setPriceLevel(2);

        businessService.update(7L, request, EMAIL);

        assertEquals("APPROVED", business.getVerificationStatus());
        assertEquals("PUBLISHED", business.getPublicationStatus());
        assertEquals("Có thêm món bánh mới", business.getShortDescription());
    }

    @Test
    @DisplayName("Đối tác đã duyệt đổi địa chỉ: về bản nháp để Admin kiểm tra lại vị trí")
    void approvedBusiness_changeAddress_needsReview() {
        PartnerBusinessRequest request = sameAsCurrent();
        request.setAddress("12 Đường Khác");

        businessService.update(7L, request, EMAIL);

        assertEquals("DRAFT", business.getVerificationStatus());
        assertEquals("DRAFT", business.getPublicationStatus());
    }

    @Test
    @DisplayName("Đổi tên, loại hình hoặc tọa độ đều tính là đổi danh tính")
    void identityFields_detected() {
        PartnerBusinessRequest renamed = sameAsCurrent();
        renamed.setName("Lưng Chừng");
        assertTrue(PartnerBusinessService.identityChanged(business, renamed));

        PartnerBusinessRequest retyped = sameAsCurrent();
        retyped.setBusinessType("RESTAURANT");
        assertTrue(PartnerBusinessService.identityChanged(business, retyped));

        PartnerBusinessRequest moved = sameAsCurrent();
        moved.setLatitude(new BigDecimal("11.9300000"));
        assertTrue(PartnerBusinessService.identityChanged(business, moved));

        assertFalse(PartnerBusinessService.identityChanged(business, sameAsCurrent()));
    }
}
