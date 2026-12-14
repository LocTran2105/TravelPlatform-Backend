package hcmute.edu.vn.backend.service;

import hcmute.edu.vn.backend.dto.AdminBusinessApprovalRequest;
import hcmute.edu.vn.backend.dto.AdminBusinessVisibilityRequest;
import hcmute.edu.vn.backend.dto.BusinessHoursRequest;
import hcmute.edu.vn.backend.dto.BusinessMediaRequest;
import hcmute.edu.vn.backend.dto.BusinessNoteRequest;
import hcmute.edu.vn.backend.dto.PartnerBusinessRequest;
import hcmute.edu.vn.backend.dto.SpecialHoursRequest;
import hcmute.edu.vn.backend.entity.PartnerBusiness;
import hcmute.edu.vn.backend.entity.PartnerBusinessMedia;
import hcmute.edu.vn.backend.entity.PartnerProfile;
import hcmute.edu.vn.backend.entity.PartnerSubmission;
import hcmute.edu.vn.backend.entity.Place;
import hcmute.edu.vn.backend.entity.User;
import hcmute.edu.vn.backend.repository.PartnerBusinessHoursRepository;
import hcmute.edu.vn.backend.repository.PartnerBusinessMediaRepository;
import hcmute.edu.vn.backend.repository.PartnerBusinessNoteRepository;
import hcmute.edu.vn.backend.repository.PartnerBusinessRepository;
import hcmute.edu.vn.backend.repository.PartnerBusinessSpecialHourRepository;
import hcmute.edu.vn.backend.repository.PartnerSubmissionRepository;
import hcmute.edu.vn.backend.repository.PlaceLinkRepository;
import hcmute.edu.vn.backend.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Mô-đun PART – đối tác quản lý cơ sở kinh doanh, giờ mở cửa, media/ghi chú, gửi duyệt và Admin xét duyệt
 * (AC-PART-03..06). Đối tác đã được duyệt được giả lập qua PartnerAccessService.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PartnerBusinessFlowTest {

    private static final String PARTNER = "partner@test.com";
    private static final String OTHER = "other.partner@test.com";
    private static final String ADMIN = "admin@test.com";

    @Mock PartnerBusinessRepository businessRepository;
    @Mock PartnerBusinessHoursRepository hoursRepository;
    @Mock PartnerBusinessSpecialHourRepository specialHourRepository;
    @Mock PartnerBusinessMediaRepository mediaRepository;
    @Mock PartnerBusinessNoteRepository noteRepository;
    @Mock PartnerSubmissionRepository submissionRepository;
    @Mock PlaceLinkRepository placeLinkRepository;
    @Mock UserRepository userRepository;
    @Mock PartnerAccessService partnerAccessService;
    @Mock PartnerAuditService auditService;
    @Mock PartnerPlaceLinkService partnerPlaceLinkService;
    @Mock OsmPlaceDiscoveryService osmPlaceDiscoveryService;
    @Mock JsonMapper jsonMapper;

    @InjectMocks PartnerBusinessService businessService;
    @InjectMocks PartnerBusinessScheduleService scheduleService;
    @InjectMocks PartnerMediaNoteService mediaNoteService;
    @InjectMocks PartnerSubmissionService submissionService;
    @InjectMocks AdminPartnerBusinessService adminService;

    private User partnerUser, admin;
    private PartnerProfile profile;
    private PartnerBusiness business;

    @BeforeEach
    void setUp() {
        partnerUser = new User();
        partnerUser.setId(5L);
        partnerUser.setEmail(PARTNER);
        partnerUser.setRole("ROLE_PARTNER");
        partnerUser.setStatus("ACTIVE");
        admin = new User();
        admin.setId(9L);
        admin.setEmail(ADMIN);
        admin.setRole("ROLE_ADMIN");
        admin.setStatus("ACTIVE");
        when(userRepository.findByEmail(PARTNER)).thenReturn(Optional.of(partnerUser));
        when(userRepository.findByEmail(ADMIN)).thenReturn(Optional.of(admin));

        profile = new PartnerProfile();
        profile.setId(3L);
        profile.setUser(partnerUser);
        profile.setDisplayName("Đồi Thông");
        profile.setVerificationStatus("APPROVED");
        when(partnerAccessService.requireApprovedPartner(PARTNER)).thenReturn(profile);
        when(partnerAccessService.requireApprovedPartner(OTHER)).thenReturn(new PartnerProfile());

        business = new PartnerBusiness();
        business.setId(40L);
        business.setPartner(profile);
        business.setName("Homestay Đồi Thông");
        business.setBusinessType("HOMESTAY");
        business.setCity("Đà Lạt");
        business.setVerificationStatus("APPROVED");
        business.setPublicationStatus("PUBLISHED");
        when(businessRepository.findByIdAndPartner_User_EmailAndDeletedAtIsNull(40L, PARTNER)).thenReturn(Optional.of(business));
        when(businessRepository.findByIdAndPartner_User_EmailAndDeletedAtIsNull(40L, OTHER)).thenReturn(Optional.empty());
        when(businessRepository.findById(40L)).thenReturn(Optional.of(business));
        when(businessRepository.save(any(PartnerBusiness.class))).thenAnswer(inv -> {
            PartnerBusiness b = inv.getArgument(0);
            if (b.getId() == null) b.setId(41L);
            return b;
        });
        when(mediaRepository.save(any(PartnerBusinessMedia.class))).thenAnswer(inv -> inv.getArgument(0));
        when(noteRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(specialHourRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(hoursRepository.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));
        when(submissionRepository.save(any(PartnerSubmission.class))).thenAnswer(inv -> inv.getArgument(0));
        when(jsonMapper.writeValueAsString(any())).thenReturn("{}");
    }

    private static PartnerBusinessRequest businessRequest(String name) {
        PartnerBusinessRequest r = new PartnerBusinessRequest();
        r.setName(name);
        r.setBusinessType("homestay");
        r.setAddress("12 Trần Phú");
        r.setCity("Đà Lạt");
        r.setLatitude(new BigDecimal("11.94"));
        r.setLongitude(new BigDecimal("108.44"));
        return r;
    }

    private static BusinessHoursRequest hours(int day, String open, String close) {
        BusinessHoursRequest h = new BusinessHoursRequest();
        h.setDayOfWeek(day);
        h.setOpenTime(open == null ? null : LocalTime.parse(open));
        h.setCloseTime(close == null ? null : LocalTime.parse(close));
        return h;
    }

    // ---------- Cơ sở kinh doanh ----------

    @Test
    @DisplayName("TC-PART-011 (đơn vị): Đối tác tạo cơ sở → DRAFT/DRAFT/OPEN, loại hình viết hoa, slug không dấu và không trùng")
    void createBusiness() {
        when(businessRepository.existsBySlug("homestay-doi-thong")).thenReturn(true);
        PartnerBusiness saved = businessService.create(businessRequest("Homestay Đồi Thông"), PARTNER);
        assertThat(saved.getPartner()).isSameAs(profile);
        assertThat(saved.getBusinessType()).isEqualTo("HOMESTAY");
        assertThat(saved.getSlug()).isEqualTo("homestay-doi-thong-2");
        assertThat(saved.getVerificationStatus()).isEqualTo("DRAFT");
        assertThat(saved.getPublicationStatus()).isEqualTo("DRAFT");
        assertThat(saved.getOperatingStatus()).isEqualTo("OPEN");
        assertThat(saved.getCountryCode()).isEqualTo("VN");
        assertThat(saved.getCurrency()).isEqualTo("VND");
    }

    @Test
    @DisplayName("TC-PART-012: Loại hình lạ, chỉ có vĩ độ, vĩ độ 91, mức giá 5 → từ chối")
    void createBusiness_invalid() {
        PartnerBusinessRequest r1 = businessRequest("A");
        r1.setBusinessType("CASINO");
        assertThatThrownBy(() -> businessService.create(r1, PARTNER)).hasMessage("Loại hình kinh doanh không hợp lệ.");
        PartnerBusinessRequest r2 = businessRequest("A");
        r2.setLongitude(null);
        assertThatThrownBy(() -> businessService.create(r2, PARTNER)).hasMessage("Latitude và longitude phải được nhập cùng nhau.");
        PartnerBusinessRequest r3 = businessRequest("A");
        r3.setLatitude(new BigDecimal("91"));
        assertThatThrownBy(() -> businessService.create(r3, PARTNER)).hasMessage("Latitude không hợp lệ.");
        PartnerBusinessRequest r4 = businessRequest("A");
        r4.setPriceLevel(5);
        assertThatThrownBy(() -> businessService.create(r4, PARTNER)).hasMessage("priceLevel phải nằm trong khoảng từ 1 đến 4.");
        verify(businessRepository, never()).save(any());
    }

    @Test
    @DisplayName("TC-PART-013: Đổi tên (danh tính) cơ sở đã duyệt → quay về DRAFT (phải gửi duyệt lại); đang chờ duyệt → không sửa/ẩn được")
    void updateBusiness_resetsToDraft() {
        businessService.update(40L, businessRequest("Homestay Đồi Thông Mới"), PARTNER);
        assertThat(business.getVerificationStatus()).isEqualTo("DRAFT");
        assertThat(business.getPublicationStatus()).isEqualTo("DRAFT");
        assertThat(business.getSlug()).isEqualTo("homestay-doi-thong-moi");

        business.setVerificationStatus("PENDING_REVIEW");
        assertThatThrownBy(() -> businessService.update(40L, businessRequest("X"), PARTNER))
                .hasMessageStartingWith("Địa điểm đang chờ Admin xét duyệt.");
        assertThatThrownBy(() -> businessService.softDelete(40L, PARTNER))
                .hasMessageStartingWith("Địa điểm đang chờ Admin xét duyệt.");
    }

    @Test
    @DisplayName("TC-PART-014: Đối tác khác sửa/xóa cơ sở không thuộc mình → “không có quyền quản lý”; xóa là xóa mềm và ẩn")
    void ownershipAndSoftDelete() {
        assertThatThrownBy(() -> businessService.update(40L, businessRequest("X"), OTHER))
                .hasMessageContaining("bạn không có quyền quản lý");
        assertThatThrownBy(() -> businessService.softDelete(40L, OTHER))
                .hasMessageContaining("bạn không có quyền quản lý");
        businessService.softDelete(40L, PARTNER);
        assertThat(business.getDeletedAt()).isNotNull();
        assertThat(business.getPublicationStatus()).isEqualTo("HIDDEN");
        verify(businessRepository, never()).delete(any());
    }

    // ---------- Giờ mở cửa ----------

    @Test
    @DisplayName("TC-PART-015 (đơn vị): Thay giờ mở cửa cả tuần; ngày nghỉ bỏ giờ; cơ sở đã duyệt vẫn giữ APPROVED/PUBLISHED (không cần duyệt lại)")
    void replaceHours() {
        BusinessHoursRequest sunday = hours(7, "08:00", "17:00");
        sunday.setClosed(true);
        var saved = scheduleService.replaceHours(40L, List.of(hours(1, "07:00", "22:00"), sunday), PARTNER);
        assertThat(saved).hasSize(2);
        assertThat(saved.get(1).getOpenTime()).isNull();
        verify(hoursRepository).deleteByBusiness_Id(40L);
        // Từ f5c3693: đổi giờ mở cửa không phải đổi danh tính nên cơ sở đã duyệt vẫn công khai.
        assertThat(business.getVerificationStatus()).isEqualTo("APPROVED");
        assertThat(business.getPublicationStatus()).isEqualTo("PUBLISHED");
    }

    @Test
    @DisplayName("TC-PART-016: Giờ đóng ≤ giờ mở, trùng ngày, ngày 8, hoặc 8 dòng → từ chối, không xóa giờ cũ")
    void replaceHours_invalid() {
        assertThatThrownBy(() -> scheduleService.replaceHours(40L, List.of(hours(1, "22:00", "07:00")), PARTNER))
                .hasMessage("Giờ mở cửa phải nhỏ hơn giờ đóng cửa.");
        assertThatThrownBy(() -> scheduleService.replaceHours(40L, List.of(hours(1, "08:00", "08:00")), PARTNER))
                .hasMessage("Giờ mở cửa phải nhỏ hơn giờ đóng cửa.");
        assertThatThrownBy(() -> scheduleService.replaceHours(40L,
                List.of(hours(2, "08:00", "17:00"), hours(2, "09:00", "18:00")), PARTNER))
                .hasMessage("Không được khai báo trùng ngày trong tuần.");
        assertThatThrownBy(() -> scheduleService.replaceHours(40L, List.of(hours(8, "08:00", "17:00")), PARTNER))
                .hasMessage("dayOfWeek phải từ 1 đến 7.");
        List<BusinessHoursRequest> eight = new java.util.ArrayList<>();
        for (int i = 1; i <= 8; i++) eight.add(hours(Math.min(i, 7), "08:00", "17:00"));
        assertThatThrownBy(() -> scheduleService.replaceHours(40L, eight, PARTNER))
                .hasMessage("Danh sách giờ hoạt động không hợp lệ.");
        verify(hoursRepository, never()).deleteByBusiness_Id(anyLong());
    }

    @Test
    @DisplayName("TC-PART-017: Giờ đặc biệt: khoảng ngày đảo ngược → từ chối; cùng ngày thì cập nhật bản ghi cũ")
    void specialHours() {
        assertThatThrownBy(() -> scheduleService.getSpecialHours(40L, LocalDate.of(2026, 2, 10), LocalDate.of(2026, 2, 1), PARTNER))
                .hasMessage("Khoảng ngày không hợp lệ.");
        SpecialHoursRequest tet = new SpecialHoursRequest();
        tet.setSpecialDate(LocalDate.of(2027, 2, 6));
        tet.setClosed(true);
        tet.setNote("Nghỉ Tết");
        var existing = new hcmute.edu.vn.backend.entity.PartnerBusinessSpecialHour();
        when(specialHourRepository.findByBusiness_IdAndSpecialDate(40L, tet.getSpecialDate())).thenReturn(Optional.of(existing));
        assertThat(scheduleService.saveSpecialHour(40L, tet, PARTNER)).isSameAs(existing);
        assertThat(existing.getClosed()).isTrue();
        assertThat(existing.getNote()).isEqualTo("Nghỉ Tết");
    }

    @Test
    @DisplayName("TC-PART-018: Lý do giờ đặc biệt 256 ký tự → báo lỗi nhập liệu (cột reason 255 ký tự), không ghi DB")
    void specialHourNote_tooLong() {
        SpecialHoursRequest r = new SpecialHoursRequest();
        r.setSpecialDate(LocalDate.of(2027, 1, 1));
        r.setClosed(true);
        r.setNote("a".repeat(256));
        assertThatThrownBy(() -> scheduleService.saveSpecialHour(40L, r, PARTNER))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Lý do không được vượt quá 255 ký tự.");
        verify(specialHourRepository, never()).save(any());
    }

    // ---------- Media và ghi chú ----------

    @Test
    @DisplayName("TC-PART-019 (đơn vị): Thêm ảnh bìa mới → các ảnh cũ bỏ cờ bìa; loại media lạ hoặc thứ tự âm → từ chối")
    void addMedia() {
        PartnerBusinessMedia old = new PartnerBusinessMedia();
        old.setCover(true);
        when(mediaRepository.findByBusiness_IdOrderBySortOrderAscIdAsc(40L)).thenReturn(List.of(old));
        BusinessMediaRequest r = new BusinessMediaRequest();
        r.setMediaUrl(" https://cdn.test/a.jpg ");
        r.setCover(true);
        PartnerBusinessMedia saved = mediaNoteService.addMedia(40L, r, PARTNER);
        assertThat(saved.getCover()).isTrue();
        assertThat(saved.getMediaType()).isEqualTo("IMAGE");
        assertThat(saved.getMediaUrl()).isEqualTo("https://cdn.test/a.jpg");
        assertThat(old.getCover()).isFalse();

        BusinessMediaRequest bad = new BusinessMediaRequest();
        bad.setMediaUrl("https://cdn.test/a.pdf");
        bad.setMediaType("PDF");
        assertThatThrownBy(() -> mediaNoteService.addMedia(40L, bad, PARTNER)).hasMessage("mediaType chỉ nhận IMAGE hoặc VIDEO.");
        bad.setMediaType("IMAGE");
        bad.setSortOrder(-1);
        assertThatThrownBy(() -> mediaNoteService.addMedia(40L, bad, PARTNER)).hasMessage("Thứ tự media không được âm.");
    }

    @Test
    @DisplayName("TC-PART-020: Chú thích ảnh 501 ký tự hoặc đường dẫn 1001 ký tự → báo lỗi nhập liệu, không ghi DB")
    void mediaLengths() {
        BusinessMediaRequest caption = new BusinessMediaRequest();
        caption.setMediaUrl("https://cdn.test/a.jpg");
        caption.setCaption("a".repeat(501));
        assertThatThrownBy(() -> mediaNoteService.addMedia(40L, caption, PARTNER))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Chú thích media không được vượt quá 500 ký tự.");

        BusinessMediaRequest url = new BusinessMediaRequest();
        url.setMediaUrl("https://cdn.test/" + "a".repeat(990));
        assertThatThrownBy(() -> mediaNoteService.addMedia(40L, url, PARTNER))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Đường dẫn media không được vượt quá 1000 ký tự.");
        verify(mediaRepository, never()).save(any());
    }

    @Test
    @DisplayName("TC-PART-021: Ghi chú: thiếu tiêu đề → từ chối; tiêu đề 256 ký tự → báo lỗi nhập liệu; xóa ghi chú là tắt active")
    void notes() {
        BusinessNoteRequest empty = new BusinessNoteRequest();
        empty.setTitle(" ");
        empty.setContent("Nội dung");
        assertThatThrownBy(() -> mediaNoteService.saveNote(40L, null, empty, PARTNER))
                .hasMessage("Tiêu đề và nội dung ghi chú không được để trống.");

        BusinessNoteRequest longTitle = new BusinessNoteRequest();
        longTitle.setTitle("a".repeat(256));
        longTitle.setContent("Nội dung");
        assertThatThrownBy(() -> mediaNoteService.saveNote(40L, null, longTitle, PARTNER))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Tiêu đề ghi chú không được vượt quá 255 ký tự.");
        verify(noteRepository, never()).save(any());

        var note = new hcmute.edu.vn.backend.entity.PartnerBusinessNote();
        note.setTitle("Mẹo");
        note.setActive(true);
        when(noteRepository.findByIdAndBusiness_Id(7L, 40L)).thenReturn(Optional.of(note));
        mediaNoteService.deleteNote(40L, 7L, PARTNER);
        assertThat(note.getActive()).isFalse();
        verify(noteRepository, never()).delete(any());
    }

    // ---------- Gửi duyệt và Admin xét duyệt ----------

    @Test
    @DisplayName("TC-PART-022 (đơn vị): Gửi duyệt → yêu cầu PENDING kèm bản chụp JSON, cơ sở PENDING_REVIEW; gửi lần 2 khi đang chờ → từ chối")
    void submitForReview() {
        business.setVerificationStatus("DRAFT");
        PartnerSubmission s = submissionService.submitBusiness(40L, PARTNER);
        assertThat(s.getStatus()).isEqualTo("PENDING");
        assertThat(s.getSubmissionType()).isEqualTo("BUSINESS_PROFILE");
        assertThat(s.getSubmissionData()).isEqualTo("{}");
        assertThat(business.getVerificationStatus()).isEqualTo("PENDING_REVIEW");

        assertThatThrownBy(() -> submissionService.submitBusiness(40L, PARTNER))
                .hasMessage("Địa điểm đang chờ Admin xét duyệt.");
        business.setVerificationStatus("DRAFT");
        when(submissionRepository.existsByBusiness_IdAndStatus(40L, "PENDING")).thenReturn(true);
        assertThatThrownBy(() -> submissionService.submitBusiness(40L, PARTNER))
                .hasMessage("Cơ sở kinh doanh đã có yêu cầu duyệt đang chờ xử lý.");
    }

    private PartnerSubmission pendingSubmission() {
        business.setVerificationStatus("PENDING_REVIEW");
        business.setPublicationStatus("DRAFT");
        PartnerSubmission s = new PartnerSubmission();
        s.setId(60L);
        s.setBusiness(business);
        s.setSubmittedBy(partnerUser);
        s.setSubmissionType("BUSINESS_PROFILE");
        s.setStatus("PENDING");
        when(submissionRepository.findByIdForReview(60L)).thenReturn(Optional.of(s));
        return s;
    }

    @Test
    @DisplayName("TC-PART-023 (đơn vị): Admin duyệt (gắn địa điểm PARTNER) → cơ sở APPROVED/PUBLISHED, ảnh chờ duyệt được duyệt theo")
    void approveSubmission() {
        PartnerSubmission s = pendingSubmission();
        Place place = new Place();
        place.setId(800L);
        when(partnerPlaceLinkService.createPartnerPlace(eq(40L), any(), any())).thenReturn(place);
        PartnerBusinessMedia img = new PartnerBusinessMedia();
        img.setMediaType("IMAGE");
        img.setModerationStatus("PENDING");
        when(mediaRepository.findByBusiness_IdOrderBySortOrderAscIdAsc(40L)).thenReturn(List.of(img));

        var res = adminService.approveSubmission(60L, new AdminBusinessApprovalRequest("OK", "partner", null, null, null), ADMIN);
        assertThat(res.status()).isEqualTo("APPROVED");
        assertThat(s.getReviewedBy()).isSameAs(admin);
        assertThat(business.getVerificationStatus()).isEqualTo("APPROVED");
        assertThat(business.getPublicationStatus()).isEqualTo("PUBLISHED");
        assertThat(img.getModerationStatus()).isEqualTo("APPROVED");
    }

    @Test
    @DisplayName("TC-PART-024: Duyệt thiếu lựa chọn địa điểm, chọn OSM mà không có POI, provider lạ, hoặc yêu cầu đã xử lý → từ chối")
    void approveSubmission_invalid() {
        PartnerSubmission s = pendingSubmission();
        assertThatThrownBy(() -> adminService.approveSubmission(60L, null, ADMIN))
                .hasMessage("Thiếu lựa chọn địa điểm OSM/PARTNER của Admin.");
        assertThatThrownBy(() -> adminService.approveSubmission(60L, new AdminBusinessApprovalRequest(null, "OSM", null, null, null), ADMIN))
                .hasMessage("Admin phải chọn một OSM POI trên bản đồ.");
        assertThatThrownBy(() -> adminService.approveSubmission(60L, new AdminBusinessApprovalRequest(null, "GOOGLE", 1L, null, null), ADMIN))
                .hasMessage("placeProvider phải là OSM hoặc PARTNER.");
        s.setStatus("APPROVED");
        assertThatThrownBy(() -> adminService.approveSubmission(60L, new AdminBusinessApprovalRequest(null, "PARTNER", null, null, null), ADMIN))
                .hasMessage("Yêu cầu này đã được xử lý trước đó.");
        assertThat(business.getPublicationStatus()).isEqualTo("DRAFT");
    }

    @Test
    @DisplayName("TC-PART-025: Admin từ chối phải có lý do → cơ sở REJECTED/DRAFT kèm lý do cho đối tác")
    void rejectSubmission() {
        pendingSubmission();
        assertThatThrownBy(() -> adminService.rejectSubmission(60L, " ", ADMIN)).hasMessage("Vui lòng nhập lý do từ chối.");
        adminService.rejectSubmission(60L, "Ảnh không đúng cơ sở", ADMIN);
        assertThat(business.getVerificationStatus()).isEqualTo("REJECTED");
        assertThat(business.getPublicationStatus()).isEqualTo("DRAFT");
        assertThat(business.getRejectionReason()).isEqualTo("Ảnh không đúng cơ sở");
    }

    @Test
    @DisplayName("TC-PART-026: Admin chỉ công khai được cơ sở đã duyệt; trạng thái lạ → từ chối; người không phải Admin → từ chối")
    void updateVisibility() {
        business.setVerificationStatus("REJECTED");
        assertThatThrownBy(() -> adminService.updateVisibility(40L, new AdminBusinessVisibilityRequest("published"), ADMIN))
                .hasMessage("Chỉ Business đã được duyệt mới được công khai.");
        assertThatThrownBy(() -> adminService.updateVisibility(40L, new AdminBusinessVisibilityRequest("ARCHIVED"), ADMIN))
                .hasMessage("Trạng thái hiển thị không hợp lệ.");
        assertThatThrownBy(() -> adminService.updateVisibility(40L, new AdminBusinessVisibilityRequest("HIDDEN"), PARTNER))
                .hasMessage("Bạn không có quyền thực hiện thao tác này.");
        adminService.updateVisibility(40L, new AdminBusinessVisibilityRequest("hidden"), ADMIN);
        assertThat(business.getPublicationStatus()).isEqualTo("HIDDEN");
        verify(auditService).log(eq(ADMIN), eq(40L), eq("UPDATE_VISIBILITY"), anyString(), eq(40L), any(), eq("HIDDEN"));
    }
}
