package hcmute.edu.vn.backend.service;

import hcmute.edu.vn.backend.dto.DestinationRequest;
import hcmute.edu.vn.backend.dto.ItineraryOrderRequest;
import hcmute.edu.vn.backend.dto.ItineraryOrderRequest.DayOrder;
import hcmute.edu.vn.backend.entity.Place;
import hcmute.edu.vn.backend.entity.Trip;
import hcmute.edu.vn.backend.entity.TripDay;
import hcmute.edu.vn.backend.entity.TripDestination;
import hcmute.edu.vn.backend.entity.User;
import hcmute.edu.vn.backend.repository.PlaceRepository;
import hcmute.edu.vn.backend.repository.TripDayRepository;
import hcmute.edu.vn.backend.repository.TripDestinationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Mô-đun ITIN – kiểm thử đơn vị TripDestinationService (AC-ITIN-03 → AC-ITIN-06).
 * Phụ thuộc (repository, quyền, lịch sử thao tác) được giả lập bằng Mockito.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class TripDestinationServiceTest {

    private static final String OWNER = "owner@test.com";

    @Mock TripDestinationRepository destinationRepository;
    @Mock TripDayRepository tripDayRepository;
    @Mock TripAccessService accessService;
    @Mock TripActivityService activityService;
    @Mock PlaceRepository placeRepository;

    @InjectMocks TripDestinationService service;

    private Trip trip;
    private TripDay day1;
    private TripDay day2;

    @BeforeEach
    void setUp() {
        User owner = new User();
        owner.setId(1L);
        owner.setEmail(OWNER);
        trip = new Trip();
        trip.setId(7L);
        trip.setUser(owner);
        day1 = day(10L, 1);
        day2 = day(11L, 2);
        when(tripDayRepository.findById(10L)).thenReturn(Optional.of(day1));
        when(tripDayRepository.findById(11L)).thenReturn(Optional.of(day2));
        when(destinationRepository.findByTripDay_IdOrderByOrderIndexAsc(anyLong())).thenReturn(List.of());
        when(destinationRepository.save(any(TripDestination.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private TripDay day(Long id, int number) {
        TripDay d = new TripDay();
        d.setId(id);
        d.setTrip(trip);
        d.setDayNumber(number);
        d.setDestinations(new ArrayList<>());
        return d;
    }

    private static DestinationRequest named(String name, Double lat, Double lon) {
        DestinationRequest r = new DestinationRequest();
        r.setPlaceName(name);
        r.setLatitude(lat);
        r.setLongitude(lon);
        return r;
    }

    private TripDestination existing(Long id, TripDay day, int order, boolean customPin) {
        TripDestination d = new TripDestination();
        d.setId(id);
        d.setTripDay(day);
        d.setPlaceName("Điểm " + id);
        d.setOrderIndex(order);
        d.setCustomPin(customPin);
        day.getDestinations().add(d);
        when(destinationRepository.findById(id)).thenReturn(Optional.of(d));
        return d;
    }

    // ==================================================================
    // AC-ITIN-03: thêm điểm đến
    // ==================================================================
    @Nested
    @DisplayName("AC-ITIN-03 – thêm điểm đến")
    class AddDestination {

        @Test
        @DisplayName("TC-ITIN-014 (đơn vị): Điểm tự nhập được lưu, xếp cuối ngày")
        void manualPlace_isAppended() throws Exception {
            when(destinationRepository.findByTripDay_IdOrderByOrderIndexAsc(10L))
                    .thenReturn(List.of(new TripDestination(), new TripDestination()));

            TripDestination saved = service.addDestinationToDay(10L, named("  Hồ Xuân Hương ", 11.94, 108.44), OWNER);

            assertThat(saved.getPlaceName()).isEqualTo("Hồ Xuân Hương");
            assertThat(saved.getOrderIndex()).isEqualTo(2);
            assertThat(saved.getItemType()).isEqualTo("ATTRACTION");
            verify(activityService).log(any(Trip.class), any(String.class), any(), any(), any(), any(), any());
        }

        @Test
        @DisplayName("TC-ITIN-020: Thêm bằng placeId lấy tên, tọa độ, loại và chi phí từ Place")
        void byPlaceId_copiesPlaceData() throws Exception {
            Place place = new Place();
            place.setId(55L);
            place.setName("Quán Bún Bò");
            place.setLatitude(new BigDecimal("11.9400000"));
            place.setLongitude(new BigDecimal("108.4400000"));
            place.setPlaceType(" restaurant ");
            place.setAddress("12 Trần Phú");
            place.setEstimatedCostMin(new BigDecimal("50000"));
            when(placeRepository.findById(55L)).thenReturn(Optional.of(place));
            DestinationRequest req = new DestinationRequest();
            req.setPlaceId(55L);
            req.setEstimatedCost(new BigDecimal("999"));

            TripDestination saved = service.addDestinationToDay(10L, req, OWNER);

            assertThat(saved.getPlace()).isSameAs(place);
            assertThat(saved.getPlaceName()).isEqualTo("Quán Bún Bò");
            assertThat(saved.getLatitude()).isEqualByComparingTo("11.94");
            assertThat(saved.getItemType()).isEqualTo("RESTAURANT");
            assertThat(saved.getEstimatedCost()).isEqualByComparingTo("50000");
            assertThat(saved.getNote()).isEqualTo("12 Trần Phú");
        }

        @Test
        @DisplayName("TC-ITIN-021: placeId của đối tác chưa công khai bị từ chối, không lưu")
        void hiddenPartnerPlace_isRejected() {
            Place place = new Place();
            place.setId(56L);
            place.setName("Khách sạn ẩn");
            place.setProvider("PARTNER");
            when(placeRepository.findById(56L)).thenReturn(Optional.of(place));
            when(placeRepository.countPublicPartnerPlace(56L)).thenReturn(0L);
            DestinationRequest req = new DestinationRequest();
            req.setPlaceId(56L);

            assertThatThrownBy(() -> service.addDestinationToDay(10L, req, OWNER))
                    .hasMessageContaining("không còn công khai");
            verify(destinationRepository, never()).save(any());
        }

        @Test
        @DisplayName("TC-ITIN-016 (đơn vị): Thiếu tên khi không có placeId")
        void blankName_isRejected() {
            assertThatThrownBy(() -> service.addDestinationToDay(10L, named("   ", null, null), OWNER))
                    .hasMessage("Tên địa điểm không được để trống");
        }

        @Test
        @DisplayName("TC-ITIN-018 (đơn vị): Ngày không tồn tại")
        void unknownDay_isRejected() {
            when(tripDayRepository.findById(999L)).thenReturn(Optional.empty());
            assertThatThrownBy(() -> service.addDestinationToDay(999L, named("A", null, null), OWNER))
                    .hasMessageContaining("Không tìm thấy ngày");
        }

        @Test
        @DisplayName("Dữ liệu rỗng bị từ chối")
        void nullRequest_isRejected() {
            assertThatThrownBy(() -> service.addDestinationToDay(10L, null, OWNER))
                    .hasMessage("Dữ liệu địa điểm không hợp lệ");
        }
    }

    // ==================================================================
    // AC-ITIN-04: ràng buộc dữ liệu điểm đến
    // ==================================================================
    @Nested
    @DisplayName("AC-ITIN-04 – ràng buộc dữ liệu")
    class Constraints {

        @Test
        @DisplayName("TC-ITIN-050: Điểm tự ghim với mọi trường hợp lệ ở giữa miền giá trị được lưu đầy đủ")
        void allFieldsValid_areSaved() throws Exception {
            DestinationRequest req = named("  Quán cà phê Tùng ", 11.9404, 108.4583);
            req.setCustomPin(true);
            req.setStartTime(LocalTime.of(8, 0));
            req.setEndTime(LocalTime.of(10, 0));
            req.setEstimatedCost(new BigDecimal("150000"));
            req.setItemType("cafe");

            TripDestination saved = service.addDestinationToDay(10L, req, OWNER);

            assertThat(saved.getPlaceName()).isEqualTo("Quán cà phê Tùng");
            assertThat(saved.getCustomPin()).isTrue();
            assertThat(saved.getLatitude()).isEqualByComparingTo("11.9404");
            assertThat(saved.getLongitude()).isEqualByComparingTo("108.4583");
            assertThat(saved.getStartTime()).isEqualTo(LocalTime.of(8, 0));
            assertThat(saved.getEndTime()).isEqualTo(LocalTime.of(10, 0));
            assertThat(saved.getEstimatedCost()).isEqualByComparingTo("150000");
            assertThat(saved.getItemType()).isEqualTo("CAFE");
            verify(destinationRepository).save(any(TripDestination.class));
        }

        @Test
        @DisplayName("TC-ITIN-022: Tọa độ đúng giới hạn 90 / 180 được chấp nhận")
        void coordinatesAtLimit_areAccepted() throws Exception {
            TripDestination saved = service.addDestinationToDay(10L, named("Cực Bắc", 90.0, 180.0), OWNER);
            assertThat(saved.getLatitude()).isEqualByComparingTo("90");
            assertThat(saved.getLongitude()).isEqualByComparingTo("180");
        }

        @Test
        @DisplayName("TC-ITIN-023: Vĩ độ 90.0001 bị từ chối")
        void latitudeOverLimit_isRejected() {
            assertThatThrownBy(() -> service.addDestinationToDay(10L, named("X", 90.0001, 0.0), OWNER))
                    .hasMessage("Tọa độ địa điểm không hợp lệ");
            verify(destinationRepository, never()).save(any());
        }

        @Test
        @DisplayName("TC-ITIN-024 (đơn vị): Chỉ có vĩ độ bị từ chối")
        void latitudeOnly_isRejected() {
            assertThatThrownBy(() -> service.addDestinationToDay(10L, named("X", 11.9, null), OWNER))
                    .hasMessage("Latitude và longitude phải được nhập cùng nhau");
        }

        @Test
        @DisplayName("TC-ITIN-025 (đơn vị): Giờ kết thúc bằng giờ bắt đầu bị từ chối")
        void endEqualsStart_isRejected() {
            DestinationRequest req = named("X", null, null);
            req.setStartTime(LocalTime.of(10, 0));
            req.setEndTime(LocalTime.of(10, 0));
            assertThatThrownBy(() -> service.addDestinationToDay(10L, req, OWNER))
                    .hasMessage("Giờ kết thúc phải sau giờ bắt đầu");
        }

        @org.junit.jupiter.params.ParameterizedTest(name = "itemType = {0}")
        @org.junit.jupiter.params.provider.ValueSource(strings = {
                "thishouldnotexistandhopefullyitwillnot",   // 38 ký tự (giá trị ZAP gửi) > cột VARCHAR(30)
                "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA",          // 31 ký tự: biên trên + 1
                "../../etc/passwd",
                "<script>"
        })
        @DisplayName("TC-ITIN-049 (hồi quy BUG-8): Loại địa điểm sai định dạng hoặc dài hơn 30 ký tự bị từ chối, không lưu")
        void invalidItemType_isRejected(String itemType) {
            DestinationRequest req = named("Quán mới", 11.94, 108.45);
            req.setItemType(itemType);
            assertThatThrownBy(() -> service.addDestinationToDay(10L, req, OWNER))
                    .hasMessage("Loại địa điểm không hợp lệ");
            verify(destinationRepository, never()).save(any());
        }

        @Test
        @DisplayName("TC-ITIN-049 (biên): Loại địa điểm đúng 30 ký tự và chữ thường được chấp nhận, chuẩn hóa chữ hoa")
        void itemTypeAtLimit_isAccepted() throws Exception {
            DestinationRequest req = named("Quán mới", 11.94, 108.45);
            req.setItemType("A".repeat(30));
            assertThat(service.addDestinationToDay(10L, req, OWNER).getItemType()).isEqualTo("A".repeat(30));
            DestinationRequest lower = named("Quán mới 2", 11.94, 108.45);
            lower.setItemType("restaurant");
            assertThat(service.addDestinationToDay(10L, lower, OWNER).getItemType()).isEqualTo("RESTAURANT");
        }

        @Test
        @DisplayName("TC-ITIN-051 (hồi quy BUG-9): Tên địa điểm tự nhập 256 ký tự bị từ chối, không lưu; đúng 255 ký tự được chấp nhận")
        void placeName256_isRejected() throws Exception {
            DestinationRequest tooLong = named("a".repeat(256), 11.94, 108.45);
            assertThatThrownBy(() -> service.addDestinationToDay(10L, tooLong, OWNER))
                    .hasMessage("Tên địa điểm dài tối đa 255 ký tự");
            verify(destinationRepository, never()).save(any());

            DestinationRequest max = named("a".repeat(255), 11.94, 108.45);
            assertThat(service.addDestinationToDay(10L, max, OWNER).getPlaceName()).hasSize(255);
        }

        @Test
        @DisplayName("TC-ITIN-026: Chi phí bằng 0 được chấp nhận")
        void zeroCost_isAccepted() throws Exception {
            DestinationRequest req = named("Công viên", null, null);
            req.setEstimatedCost(BigDecimal.ZERO);
            assertThat(service.addDestinationToDay(10L, req, OWNER).getEstimatedCost()).isEqualByComparingTo("0");
        }

        @Test
        @DisplayName("TC-ITIN-027: Chi phí 1.000.000.000.001 bị từ chối")
        void costOverMax_isRejected() {
            DestinationRequest req = named("Resort", null, null);
            req.setEstimatedCost(new BigDecimal("1000000000001"));
            assertThatThrownBy(() -> service.addDestinationToDay(10L, req, OWNER))
                    .hasMessage("Chi phí ước tính không hợp lệ");
        }

        @Test
        @DisplayName("TC-ITIN-028 (đơn vị): Chi phí âm bị từ chối")
        void negativeCost_isRejected() {
            DestinationRequest req = named("X", null, null);
            req.setEstimatedCost(new BigDecimal("-1"));
            assertThatThrownBy(() -> service.addDestinationToDay(10L, req, OWNER))
                    .hasMessage("Chi phí ước tính không hợp lệ");
        }

        @Test
        @DisplayName("TC-ITIN-029: Điểm tự ghim tên đúng 120 ký tự được chấp nhận")
        void pinName120_isAccepted() throws Exception {
            DestinationRequest req = named("a".repeat(120), 11.9, 108.4);
            req.setCustomPin(true);
            TripDestination saved = service.addDestinationToDay(10L, req, OWNER);
            assertThat(saved.getCustomPin()).isTrue();
            assertThat(saved.getPlaceName()).hasSize(120);
        }

        @Test
        @DisplayName("TC-ITIN-030: Điểm tự ghim tên 121 ký tự bị từ chối")
        void pinName121_isRejected() {
            DestinationRequest req = named("a".repeat(121), 11.9, 108.4);
            req.setCustomPin(true);
            assertThatThrownBy(() -> service.addDestinationToDay(10L, req, OWNER))
                    .hasMessage("Tên điểm ghim tối đa 120 ký tự");
        }

        @Test
        @DisplayName("TC-ITIN-031: Điểm tự ghim không có tọa độ bị từ chối")
        void pinWithoutCoordinates_isRejected() {
            DestinationRequest req = named("Nhà bạn", null, null);
            req.setCustomPin(true);
            assertThatThrownBy(() -> service.addDestinationToDay(10L, req, OWNER))
                    .hasMessage("Điểm tự ghim cần có vị trí trên bản đồ");
        }

        @Test
        @DisplayName("Điểm tự ghim không được gắn placeId")
        void pinWithPlaceId_isRejected() {
            Place place = new Place();
            place.setId(57L);
            place.setName("Có sẵn");
            when(placeRepository.findById(57L)).thenReturn(Optional.of(place));
            DestinationRequest req = named("Pin", 11.0, 108.0);
            req.setPlaceId(57L);
            req.setCustomPin(true);
            assertThatThrownBy(() -> service.addDestinationToDay(10L, req, OWNER))
                    .hasMessage("Điểm tự ghim không gắn với địa điểm có sẵn trong hệ thống");
        }

        @Test
        @DisplayName("Thứ tự âm bị từ chối")
        void negativeOrder_isRejected() {
            DestinationRequest req = named("X", null, null);
            req.setOrderIndex(-1);
            assertThatThrownBy(() -> service.addDestinationToDay(10L, req, OWNER))
                    .hasMessage("Thứ tự địa điểm không hợp lệ");
        }
    }

    // ==================================================================
    // AC-ITIN-05: sửa và xóa điểm đến
    // ==================================================================
    @Nested
    @DisplayName("AC-ITIN-05 – sửa và xóa điểm đến")
    class UpdateAndDelete {

        @Test
        @DisplayName("TC-ITIN-034: Khung giờ 23:59 hợp lệ")
        void time2359_isAccepted() {
            assertThatCode(() -> TripDestinationService.validateTimeRange("23:59")).doesNotThrowAnyException();
            assertThatCode(() -> TripDestinationService.validateTimeRange("08:00 - 23:59")).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("TC-ITIN-035: Khung giờ 24:00 bị từ chối")
        void time2400_isRejected() {
            assertThatThrownBy(() -> TripDestinationService.validateTimeRange("24:00"))
                    .hasMessage("Giờ không hợp lệ");
        }

        @Test
        @DisplayName("Khung giờ kết thúc trước bắt đầu / sai định dạng bị từ chối, rỗng thành null")
        void timeRange_otherCases() throws Exception {
            assertThatThrownBy(() -> TripDestinationService.validateTimeRange("10:00 - 09:00"))
                    .hasMessage("Giờ kết thúc phải sau giờ bắt đầu");
            assertThatThrownBy(() -> TripDestinationService.validateTimeRange("sáng"))
                    .hasMessageContaining("Giờ không hợp lệ");
            assertThat(TripDestinationService.validateTimeRange("  ")).isNull();
        }

        @Test
        @DisplayName("TC-ITIN-032/033 (đơn vị): Sửa note, time, giờ, chi phí, đã ghé, loại")
        void validFields_areSaved() throws Exception {
            TripDestination d = existing(30L, day1, 0, false);
            service.updateDestinationProperty(30L, "note", "Mang áo ấm", OWNER);
            service.updateDestinationProperty(30L, "time", "08:00 - 10:00", OWNER);
            service.updateDestinationProperty(30L, "startTime", "08:00", OWNER);
            service.updateDestinationProperty(30L, "endTime", "10:30", OWNER);
            service.updateDestinationProperty(30L, "estimatedCost", "150000", OWNER);
            service.updateDestinationProperty(30L, "isVisited", true, OWNER);
            service.updateDestinationProperty(30L, "itemType", "cafe", OWNER);
            service.updateDestinationProperty(30L, "cost", "100k", OWNER);

            assertThat(d.getNote()).isEqualTo("Mang áo ấm");
            assertThat(d.getTimeRange()).isEqualTo("08:00 - 10:00");
            assertThat(d.getStartTime()).isEqualTo(LocalTime.of(8, 0));
            assertThat(d.getEndTime()).isEqualTo(LocalTime.of(10, 30));
            assertThat(d.getEstimatedCost()).isEqualByComparingTo("150000");
            assertThat(d.getIsVisited()).isTrue();
            assertThat(d.getItemType()).isEqualTo("CAFE");
            assertThat(d.getCost()).isEqualTo("100k");
        }

        @Test
        @DisplayName("Giờ bắt đầu/kết thúc mâu thuẫn hoặc sai định dạng bị từ chối")
        void inconsistentTimes_areRejected() throws Exception {
            TripDestination d = existing(31L, day1, 0, false);
            d.setStartTime(LocalTime.of(9, 0));
            d.setEndTime(LocalTime.of(10, 0));
            assertThatThrownBy(() -> service.updateDestinationProperty(31L, "endTime", "08:00", OWNER))
                    .hasMessage("Giờ kết thúc phải sau giờ bắt đầu");
            assertThatThrownBy(() -> service.updateDestinationProperty(31L, "startTime", "11:00", OWNER))
                    .hasMessage("Giờ kết thúc phải sau giờ bắt đầu");
            assertThatThrownBy(() -> service.updateDestinationProperty(31L, "startTime", "9h", OWNER))
                    .hasMessageContaining("Định dạng giờ không hợp lệ");
            assertThatThrownBy(() -> service.updateDestinationProperty(31L, "itemType", "hack!", OWNER))
                    .hasMessage("Loại địa điểm không hợp lệ");
        }

        @Test
        @DisplayName("TC-ITIN-036 (đơn vị): Trường không hỗ trợ bị từ chối")
        void unknownField_isRejected() {
            existing(32L, day1, 0, false);
            assertThatThrownBy(() -> service.updateDestinationProperty(32L, "owner", 1, OWNER))
                    .hasMessage("Trường cần cập nhật không hợp lệ");
        }

        @Test
        @DisplayName("TC-ITIN-037: Sửa tên điểm đến không phải điểm tự ghim bị từ chối")
        void renameNonPin_isRejected() {
            existing(33L, day1, 0, false);
            assertThatThrownBy(() -> service.updateDestinationProperty(33L, "placeName", "Tên mới", OWNER))
                    .hasMessage("Chỉ sửa được tên và vị trí của điểm tự ghim");
            assertThatThrownBy(() -> service.updateDestinationProperty(33L, "location",
                    Map.of("latitude", 1, "longitude", 2), OWNER))
                    .hasMessage("Chỉ sửa được tên và vị trí của điểm tự ghim");
        }

        @Test
        @DisplayName("Điểm tự ghim sửa được tên và vị trí; vị trí sai bị từ chối")
        void pinRenameAndMove() throws Exception {
            TripDestination d = existing(34L, day1, 0, true);
            service.updateDestinationProperty(34L, "placeName", "  Nhà bà ngoại ", OWNER);
            service.updateDestinationProperty(34L, "location", Map.of("latitude", "10.5", "longitude", 106.7), OWNER);
            assertThat(d.getPlaceName()).isEqualTo("Nhà bà ngoại");
            assertThat(d.getLatitude()).isEqualByComparingTo("10.5");
            assertThatThrownBy(() -> service.updateDestinationProperty(34L, "location",
                    Map.of("latitude", 91, "longitude", 0), OWNER)).hasMessage("Tọa độ không hợp lệ");
            assertThatThrownBy(() -> service.updateDestinationProperty(34L, "location", "x", OWNER))
                    .hasMessage("Vị trí không hợp lệ");
            assertThatThrownBy(() -> service.updateDestinationProperty(34L, "placeName", " ", OWNER))
                    .hasMessage("Tên địa điểm không được để trống");
        }

        @Test
        @DisplayName("TC-ITIN-041: Chi phí sửa không phải số bị từ chối; âm, quá lớn bị từ chối; rỗng thành 0")
        void invalidMoney_isRejected() throws Exception {
            TripDestination d = existing(35L, day1, 0, false);
            assertThatThrownBy(() -> service.updateDestinationProperty(35L, "estimatedCost", "abc", OWNER))
                    .hasMessage("Số tiền không hợp lệ");
            assertThatThrownBy(() -> service.updateDestinationProperty(35L, "estimatedCost", "-5", OWNER))
                    .hasMessage("Số tiền không được âm");
            assertThatThrownBy(() -> service.updateDestinationProperty(35L, "estimatedCost", "1000000000001", OWNER))
                    .hasMessage("Số tiền quá lớn");
            service.updateDestinationProperty(35L, "estimatedCost", "", OWNER);
            assertThat(d.getEstimatedCost()).isEqualByComparingTo("0");
        }

        @Test
        @DisplayName("TC-ITIN-039 (đơn vị): Xóa điểm đến gỡ khỏi ngày và ghi lịch sử")
        void delete_removesFromDay() throws Exception {
            TripDestination d = existing(36L, day1, 0, false);
            service.deleteDestination(36L, OWNER);
            verify(destinationRepository).delete(d);
            assertThat(day1.getDestinations()).doesNotContain(d);
        }

        @Test
        @DisplayName("Sửa/xóa điểm đến không tồn tại")
        void unknownDestination_isRejected() {
            when(destinationRepository.findById(404L)).thenReturn(Optional.empty());
            assertThatThrownBy(() -> service.updateDestinationProperty(404L, "note", "x", OWNER))
                    .hasMessageContaining("Không tìm thấy");
            assertThatThrownBy(() -> service.deleteDestination(404L, OWNER))
                    .hasMessageContaining("Không tìm thấy");
        }
    }

    // ==================================================================
    // AC-ITIN-06: sắp xếp lại lịch trình
    // ==================================================================
    @Nested
    @DisplayName("AC-ITIN-06 – sắp xếp lại")
    class Reorder {

        @Test
        @DisplayName("TC-ITIN-048: Danh sách ngày rỗng bị từ chối")
        void emptyDays_isRejected() {
            assertThatThrownBy(() -> service.reorderItinerary(new ItineraryOrderRequest(List.of()), OWNER))
                    .hasMessage("Thiếu thứ tự lịch trình cần lưu");
            assertThatThrownBy(() -> service.reorderItinerary(null, OWNER))
                    .hasMessage("Thiếu thứ tự lịch trình cần lưu");
        }

        @Test
        @DisplayName("TC-ITIN-042/043 (đơn vị): Đổi thứ tự trong ngày và chuyển sang ngày khác; điểm không gửi xếp cuối")
        void reorderAndMove() throws Exception {
            TripDestination a = existing(40L, day1, 0, false);
            TripDestination b = existing(41L, day1, 1, false);
            TripDestination c = existing(42L, day1, 2, false);

            service.reorderItinerary(new ItineraryOrderRequest(List.of(
                    new DayOrder(10L, List.of(b.getId())),
                    new DayOrder(11L, List.of(a.getId())))), OWNER);

            assertThat(b.getOrderIndex()).isZero();
            assertThat(c.getOrderIndex()).isEqualTo(1);          // không gửi lên -> xếp sau
            assertThat(a.getTripDay()).isSameAs(day2);
            assertThat(a.getOrderIndex()).isZero();
            assertThat(day2.getDestinations()).contains(a);
            assertThat(day1.getDestinations()).doesNotContain(a);
        }

        @Test
        @DisplayName("TC-ITIN-045 (đơn vị): Danh sách trùng id bị từ chối")
        void duplicateIds_areRejected() {
            TripDestination a = existing(43L, day1, 0, false);
            assertThatThrownBy(() -> service.reorderItinerary(new ItineraryOrderRequest(List.of(
                    new DayOrder(10L, List.of(a.getId(), a.getId())))), OWNER))
                    .hasMessageContaining("bị trùng");
        }

        @Test
        @DisplayName("TC-ITIN-046 (đơn vị): Ngày hoặc địa điểm thuộc chuyến khác bị từ chối")
        void otherTrip_isRejected() {
            Trip other = new Trip();
            other.setId(8L);
            TripDay foreignDay = new TripDay();
            foreignDay.setId(20L);
            foreignDay.setTrip(other);
            foreignDay.setDestinations(new ArrayList<>());
            when(tripDayRepository.findById(20L)).thenReturn(Optional.of(foreignDay));
            assertThatThrownBy(() -> service.reorderItinerary(new ItineraryOrderRequest(List.of(
                    new DayOrder(10L, List.of()), new DayOrder(20L, List.of()))), OWNER))
                    .hasMessage("Các ngày không thuộc cùng một chuyến đi");

            TripDestination foreign = new TripDestination();
            foreign.setId(44L);
            foreign.setTripDay(foreignDay);
            when(destinationRepository.findById(44L)).thenReturn(Optional.of(foreign));
            assertThatThrownBy(() -> service.reorderItinerary(new ItineraryOrderRequest(List.of(
                    new DayOrder(10L, List.of(44L)))), OWNER))
                    .hasMessage("Địa điểm không thuộc chuyến đi này");
        }
    }
}
