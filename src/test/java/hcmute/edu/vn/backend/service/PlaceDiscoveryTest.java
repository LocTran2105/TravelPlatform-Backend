package hcmute.edu.vn.backend.service;

import hcmute.edu.vn.backend.controller.PlaceSearchController;
import hcmute.edu.vn.backend.dto.PlaceSearchResult;
import hcmute.edu.vn.backend.entity.PartnerBusiness;
import hcmute.edu.vn.backend.entity.PartnerBusinessHours;
import hcmute.edu.vn.backend.entity.PartnerBusinessNote;
import hcmute.edu.vn.backend.entity.Place;
import hcmute.edu.vn.backend.repository.PartnerBusinessHoursRepository;
import hcmute.edu.vn.backend.repository.PartnerBusinessNoteRepository;
import hcmute.edu.vn.backend.repository.PartnerBusinessRepository;
import hcmute.edu.vn.backend.repository.PlaceLinkRepository;
import hcmute.edu.vn.backend.repository.PlaceRepository;
import hcmute.edu.vn.backend.repository.PublicPartnerBusinessMediaRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Mô-đun PLACE – hồ sơ địa điểm do đối tác cung cấp (PartnerPlaceProfileService) và tìm kiếm địa điểm
 * (PlaceSearchController.search) – AC-PLACE-01, AC-PLACE-03.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PlaceDiscoveryTest {

    @Mock PlaceLinkRepository placeLinkRepository;
    @Mock PartnerBusinessRepository businessRepository;
    @Mock PartnerBusinessHoursRepository hoursRepository;
    @Mock PartnerBusinessNoteRepository noteRepository;
    @Mock PublicPartnerBusinessMediaRepository mediaRepository;
    @Mock PlaceRepository placeRepository;

    @InjectMocks PartnerPlaceProfileService profileService;

    private Place place;
    private PartnerBusiness business;

    @BeforeEach
    void setUp() {
        place = new Place();
        place.setId(800L);
        place.setProvider("OSM");
        place.setPartnerBusinessId(40L);
        when(placeLinkRepository.findById(800L)).thenReturn(Optional.of(place));

        business = new PartnerBusiness();
        business.setId(40L);
        business.setName("Homestay Đồi Thông");
        business.setBusinessType("HOMESTAY");
        business.setVerificationStatus("APPROVED");
        business.setPublicationStatus("PUBLISHED");
        business.setOperatingStatus("OPEN");
        when(businessRepository.findById(40L)).thenReturn(Optional.of(business));
    }

    private static PartnerBusinessHours slot(int day, String open, String close, boolean closed, boolean nextDay) {
        PartnerBusinessHours h = new PartnerBusinessHours();
        h.setDayOfWeek(day);
        h.setOpenTime(open == null ? null : LocalTime.parse(open));
        h.setCloseTime(close == null ? null : LocalTime.parse(close));
        h.setClosed(closed);
        h.setClosesNextDay(nextDay);
        return h;
    }

    // ---------- Hồ sơ đối tác trên địa điểm ----------

    @Test
    @DisplayName("TC-PLACE-011 (đơn vị): Địa điểm gắn cơ sở đã duyệt và công khai → trả hồ sơ đối tác kèm ghi chú đang bật")
    void profile_published() {
        PartnerBusinessNote on = new PartnerBusinessNote();
        on.setTitle("Mẹo");
        on.setContent("Đến trước 7h để ngắm sương");
        on.setActive(true);
        PartnerBusinessNote off = new PartnerBusinessNote();
        off.setTitle("Cũ");
        off.setContent("Đã tắt");
        off.setActive(false);
        when(noteRepository.findByBusiness_IdOrderByCreatedAtDesc(40L)).thenReturn(List.of(on, off));

        var profile = profileService.getProfile(800L).orElseThrow();
        assertThat(profile.businessId()).isEqualTo(40L);
        assertThat(profile.name()).isEqualTo("Homestay Đồi Thông");
        assertThat(profile.notes()).extracting(n -> n.title()).containsExactly("Mẹo");
        assertThat(profile.openNow()).isNull(); // chưa khai báo giờ → không kết luận
    }

    @Test
    @DisplayName("TC-PLACE-012: Cơ sở nháp/bị từ chối/đã ẩn/đã xóa, nhà cung cấp lạ, hoặc placeId ≤ 0 → không lộ hồ sơ đối tác")
    void profile_hiddenCases() {
        business.setPublicationStatus("DRAFT");
        assertThat(profileService.getProfile(800L)).isEmpty();
        business.setPublicationStatus("PUBLISHED");
        business.setVerificationStatus("REJECTED");
        assertThat(profileService.getProfile(800L)).isEmpty();
        business.setVerificationStatus("APPROVED");
        business.setDeletedAt(LocalDateTime.now());
        assertThat(profileService.getProfile(800L)).isEmpty();
        business.setDeletedAt(null);
        place.setProvider("GOOGLE");
        assertThat(profileService.getProfile(800L)).isEmpty();
        assertThat(profileService.getProfile(0L)).isEmpty();
        assertThat(profileService.getProfile(null)).isEmpty();
    }

    @Test
    @DisplayName("TC-PLACE-013: “Đang mở cửa”: cơ sở tạm đóng → false; mở qua đêm mọi ngày → true; đóng cả tuần → false")
    void openNow() {
        List<PartnerBusinessHours> overnight = IntStream.rangeClosed(1, 7)
                .mapToObj(d -> slot(d, "00:00", "02:00", false, true)).toList();
        when(hoursRepository.findByBusiness_IdOrderByDayOfWeekAsc(40L)).thenReturn(overnight);
        assertThat(profileService.getProfile(800L).orElseThrow().openNow()).isTrue();

        business.setOperatingStatus("TEMPORARILY_CLOSED");
        assertThat(profileService.getProfile(800L).orElseThrow().openNow()).isFalse();

        business.setOperatingStatus("OPEN");
        List<PartnerBusinessHours> closed = IntStream.rangeClosed(1, 7)
                .mapToObj(d -> slot(d, null, null, true, false)).toList();
        when(hoursRepository.findByBusiness_IdOrderByDayOfWeekAsc(40L)).thenReturn(closed);
        assertThat(profileService.getProfile(800L).orElseThrow().openNow()).isFalse();
    }

    @Test
    @DisplayName("TC-PLACE-014 (biên): Giờ mở cửa hàng loạt: bỏ id null/âm, tối đa 100 id; chỉ trả cho địa điểm có cơ sở công khai")
    @SuppressWarnings("unchecked")
    void bulkHours() {
        List<Long> ids = new ArrayList<>();
        ids.add(null);
        ids.add(-5L);
        for (long i = 1; i <= 150; i++) ids.add(i);
        when(placeLinkRepository.findAllById(any())).thenReturn(List.of(place));
        when(hoursRepository.findByBusiness_IdOrderByDayOfWeekAsc(40L)).thenReturn(List.of(slot(1, "07:00", "22:00", false, false)));

        var result = profileService.getHours(ids);
        ArgumentCaptor<Iterable<Long>> asked = ArgumentCaptor.forClass(Iterable.class);
        verify(placeLinkRepository).findAllById(asked.capture());
        assertThat((Collection<Long>) asked.getValue()).hasSize(100).doesNotContainNull().allMatch(id -> id > 0);
        assertThat(result).containsOnlyKeys(800L);
        assertThat(result.get(800L).get(0).openTime()).isEqualTo("07:00");
        assertThat(profileService.getHours(List.of())).isEmpty();
    }

    // ---------- Tìm kiếm địa điểm ----------

    private static Place found(long id, String name, String destination, double lat, Long businessId) {
        Place p = new Place();
        p.setId(id);
        p.setName(name);
        p.setPlaceType("CAFE");
        p.setProvider(businessId == null ? "OVERTURE" : "OSM");
        p.setDestination(destination);
        p.setPartnerBusinessId(businessId);
        p.setLatitude(BigDecimal.valueOf(lat));
        p.setLongitude(BigDecimal.valueOf(108.43));
        return p;
    }

    @Test
    @DisplayName("TC-PLACE-015 (biên): Từ khóa < 2 ký tự → rỗng, không truy vấn; limit 50 → tối đa 10 kết quả (lấy dư 20)")
    void search_limits() {
        PlaceSearchController controller = new PlaceSearchController(placeRepository);
        assertThat(controller.search(" a ", null, 6).getBody()).isEmpty();
        verifyNoInteractions(placeRepository);

        List<Place> many = new ArrayList<>();
        for (int i = 0; i < 20; i++) many.add(found(i, "Quán số " + i, "Đà Lạt", 11.90 + i * 0.01, null));
        when(placeRepository.searchPublicPlaces(anyString(), anyString(), any(), anyInt())).thenReturn(many);
        assertThat(controller.search("Quán", null, 50).getBody()).hasSize(10);
        verify(placeRepository).searchPublicPlaces(eq("%Quán%"), eq("%Quán%"), eq(""), eq(20));
    }

    @Test
    @DisplayName("TC-PLACE-016: Kết quả cùng điểm đến của chuyến lên trước, rồi đến cơ sở đã xác minh; bản trùng trong 100 m bị gộp")
    void search_rankingAndDedupe() {
        PlaceSearchController controller = new PlaceSearchController(placeRepository);
        Place otherCity = found(1, "Cafe Tùng", "Hà Nội", 21.03, null);
        Place plain = found(2, "Cafe Tùng", "Đà Lạt", 11.9400, null);
        Place verified = found(3, "Cafe Tùng", "Đà Lạt", 11.9405, 40L); // cách bản trên ~55 m
        when(placeRepository.searchPublicPlaces(anyString(), anyString(), any(), anyInt()))
                .thenReturn(List.of(otherCity, plain, verified));
        when(placeRepository.findPublicBusinessIds(any())).thenReturn(List.of(40L));

        List<PlaceSearchResult> results = controller.search("Cafe Tùng", "Đà Lạt", 6).getBody();
        assertThat(results).extracting(PlaceSearchResult::id).containsExactly(3L, 1L);
        assertThat(results.get(0).verified()).isTrue();
        verify(placeRepository, never()).findPublicPlacesInBox(anyDouble(), anyDouble(), anyDouble(), anyDouble(), anyInt());
    }
}
