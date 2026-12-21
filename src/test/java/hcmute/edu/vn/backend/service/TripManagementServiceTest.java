package hcmute.edu.vn.backend.service;

import hcmute.edu.vn.backend.dto.MyTripResponse;
import hcmute.edu.vn.backend.dto.TripInfoRequest;
import hcmute.edu.vn.backend.dto.TripNotesRequest;
import hcmute.edu.vn.backend.dto.TripSummaryResponse;
import hcmute.edu.vn.backend.entity.Trip;
import hcmute.edu.vn.backend.entity.TripDay;
import hcmute.edu.vn.backend.entity.TripDestination;
import hcmute.edu.vn.backend.entity.User;
import hcmute.edu.vn.backend.repository.FollowRepository;
import hcmute.edu.vn.backend.repository.TripDayRepository;
import hcmute.edu.vn.backend.repository.TripDestinationRepository;
import hcmute.edu.vn.backend.repository.TripMemberRepository;
import hcmute.edu.vn.backend.repository.TripRepository;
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
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Mô-đun TRIP / ITIN – kiểm thử đơn vị các thao tác quản lý chuyến đi của TripService
 * (danh sách, chi tiết, ngân sách, quyền hiển thị, sửa thông tin, ghi chú, xóa) – AC-TRIP-05 → 08, AC-TRIP-10, AC-ITIN-01.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class TripManagementServiceTest {

    @Mock TripRepository tripRepository;
    @Mock UserRepository userRepository;
    @Mock TripDayRepository tripDayRepository;
    @Mock TripDestinationRepository tripDestinationRepository;
    @Mock TripMemberRepository tripMemberRepository;
    @Mock FollowRepository followRepository;
    @Mock TripInvitationService invitationService;
    @Mock TripAccessService accessService;
    @Mock TripActivityService activityService;
    @Mock TripCloneService tripCloneService;

    @InjectMocks TripService tripService;

    private User owner;
    private User stranger;
    private Trip trip;

    @BeforeEach
    void setUp() throws Exception {
        owner = user(1L, "a@test.com");
        stranger = user(4L, "d@test.com");
        when(userRepository.findByEmail("a@test.com")).thenReturn(Optional.of(owner));
        when(userRepository.findByEmail("d@test.com")).thenReturn(Optional.of(stranger));
        trip = tripWithDays(3, LocalDate.of(2027, 1, 10));
        when(tripRepository.findById(7L)).thenReturn(Optional.of(trip));
        when(tripRepository.save(any(Trip.class))).thenAnswer(inv -> inv.getArgument(0));
        when(accessService.requireEdit(7L, "a@test.com")).thenReturn(trip);
        doThrow(new TripAccessException(HttpStatus.FORBIDDEN, "Bạn không phải thành viên của chuyến đi này"))
                .when(accessService).requireEdit(7L, "d@test.com");
        doThrow(new TripAccessException(HttpStatus.FORBIDDEN, "Bạn không phải thành viên của chuyến đi này"))
                .when(accessService).requireEdit(any(Trip.class), eq("d@test.com"));
        when(tripDestinationRepository.countByTripIds(anyCollection())).thenReturn(List.of());
    }

    private static User user(Long id, String email) {
        User u = new User();
        u.setId(id);
        u.setEmail(email);
        u.setUsername("u" + id);
        u.setStatus("ACTIVE");
        return u;
    }

    private Trip tripWithDays(int n, LocalDate start) {
        Trip t = new Trip();
        t.setId(7L);
        t.setUser(owner);
        t.setTitle("Đà Lạt");
        t.setVisibility("PRIVATE");
        t.setStartDate(start);
        t.setEndDate(start.plusDays(n - 1L));
        t.setTripDays(new ArrayList<>());
        for (int i = 0; i < n; i++) {
            TripDay d = new TripDay();
            d.setId(100L + i);
            d.setTrip(t);
            d.setDayNumber(i + 1);
            d.setDayDate(start.plusDays(i));
            d.setDestinations(new ArrayList<>());
            t.getTripDays().add(d);
        }
        return t;
    }

    // ------------------------------------------------------------------ AC-TRIP-05 / 06

    @Test
    @DisplayName("TC-TRIP-019 (đơn vị): my-trips gắn myRole OWNER/EDITOR và placeCount")
    void myTrips_roles() throws Exception {
        MyTripResponse own = new MyTripResponse(7L, "T1", "Đà Lạt", null, null, "PRIVATE", 1, null, 1L, "A", "u1", null);
        MyTripResponse joined = new MyTripResponse(8L, "T2", "Huế", null, null, "PRIVATE", 2, null, 2L, "B", "u2", null);
        when(tripRepository.findMyTrips(1L)).thenReturn(List.of(own, joined));
        List<Object[]> roles = new ArrayList<>();
        roles.add(new Object[]{8L, "EDITOR"});
        when(tripMemberRepository.findRolesOfUser(1L)).thenReturn(roles);
        List<Object[]> counts = new ArrayList<>();
        counts.add(new Object[]{7L, 5L});
        when(tripDestinationRepository.countByTripIds(anyCollection())).thenReturn(counts);

        List<MyTripResponse> result = tripService.getMyTrips("a@test.com");

        assertThat(result).extracting(MyTripResponse::getMyRole).containsExactly("OWNER", "EDITOR");
        assertThat(result).extracting(TripSummaryResponse::getPlaceCount).containsExactly(5, 0);
        assertThatThrownBy(() -> tripService.getMyTrips("ghost@test.com")).isInstanceOf(Exception.class);
    }

    @Test
    @DisplayName("TC-TRIP-021/022/023 (đơn vị): Chủ xem chi tiết; chuyến không tồn tại 404; người lạ xem PRIVATE 403")
    void tripDetails() throws Exception {
        assertThat(tripService.getTripDetails(7L, "a@test.com")).isSameAs(trip);
        when(tripRepository.findById(999L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> tripService.getTripDetails(999L, "a@test.com"))
                .isInstanceOf(TripAccessException.class)
                .extracting(e -> ((TripAccessException) e).getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThatThrownBy(() -> tripService.getTripDetails(7L, "d@test.com"))
                .isInstanceOf(TripAccessException.class)
                .extracting(e -> ((TripAccessException) e).getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    @DisplayName("TC-TRIP-034 (đơn vị): Trang cá nhân chỉ trả chuyến được phép xem")
    void userTrips_filtersByVisibility() throws Exception {
        Trip pub = tripWithDays(1, LocalDate.of(2027, 1, 1));
        pub.setId(9L);
        pub.setVisibility("PUBLIC");
        when(userRepository.findByUsername("u1")).thenReturn(Optional.of(owner));
        when(tripRepository.findByUser_IdOrderByIdDesc(1L)).thenReturn(List.of(pub, trip));

        assertThat(tripService.getUserTrips("u1", "d@test.com")).extracting(TripSummaryResponse::getId).containsExactly(9L);
        assertThat(tripService.getUserTrips("u1", null)).extracting(TripSummaryResponse::getId).containsExactly(9L);
        assertThat(tripService.getUserTrips("u1", "a@test.com")).hasSize(2);
        when(userRepository.findByUsername("nobody")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> tripService.getUserTrips("nobody", null)).isInstanceOf(Exception.class);
    }

    // ------------------------------------------------------------------ AC-TRIP-07 / 08

    @Test
    @DisplayName("TC-TRIP-025/026 (đơn vị): Chủ xóa chuyến đi; người khác bị từ chối")
    void deleteTrip() throws Exception {
        assertThatThrownBy(() -> tripService.deleteTrip(7L, "d@test.com"))
                .hasMessage("Chỉ chủ chuyến đi mới có quyền xóa chuyến đi này");
        verify(tripRepository, never()).delete(any());
        tripService.deleteTrip(7L, "A@test.com");
        verify(tripRepository).delete(trip);
    }

    @Test
    @DisplayName("TC-TRIP-028/029/030 (đơn vị): Đổi quyền hiển thị: public → PUBLIC/APPROVED; giá trị sai; không phải chủ")
    void visibility() throws Exception {
        assertThat(tripService.updateVisibility(7L, "public", "a@test.com")).isEqualTo("PUBLIC");
        assertThat(trip.getIsPublic()).isTrue();
        assertThat(trip.getPublicStatus()).isEqualTo("APPROVED");
        assertThatThrownBy(() -> tripService.updateVisibility(7L, "SECRET", "a@test.com"))
                .hasMessage("Quyền hiển thị không hợp lệ");
        assertThatThrownBy(() -> tripService.updateVisibility(7L, "PRIVATE", "d@test.com"))
                .hasMessage("Chỉ chủ chuyến đi mới có quyền đổi quyền hiển thị");
        assertThat(trip.getVisibility()).isEqualTo("PUBLIC");
        tripService.updateVisibility(7L, "PRIVATE", "a@test.com");
        assertThat(trip.getPublicStatus()).isEqualTo("DRAFT");
    }

    @Test
    @DisplayName("TC-TRIP-040: Ngân sách: biên 0 và 1.000.000.000.000 chấp nhận; âm, vượt, null từ chối; người ngoài 403")
    void budget() throws Exception {
        assertThat(tripService.updateBudget(7L, BigDecimal.ZERO, "a@test.com")).isEqualByComparingTo("0");
        assertThat(tripService.updateBudget(7L, new BigDecimal("1000000000000"), "a@test.com"))
                .isEqualByComparingTo("1000000000000");
        assertThatThrownBy(() -> tripService.updateBudget(7L, new BigDecimal("-1"), "a@test.com"))
                .hasMessage("Ngân sách phải lớn hơn hoặc bằng 0");
        assertThatThrownBy(() -> tripService.updateBudget(7L, null, "a@test.com"))
                .hasMessage("Ngân sách phải lớn hơn hoặc bằng 0");
        assertThatThrownBy(() -> tripService.updateBudget(7L, new BigDecimal("1000000000001"), "a@test.com"))
                .hasMessage("Ngân sách quá lớn");
        assertThatThrownBy(() -> tripService.updateBudget(7L, BigDecimal.TEN, "d@test.com"))
                .isInstanceOf(TripAccessException.class);
    }

    @Test
    @DisplayName("TC-TRIP-041: Đổi ngân sách được ghi vào lịch sử chuyến đi; lưu lại đúng số cũ thì không ghi thêm")
    void budget_activityLog() throws Exception {
        trip.setTotalBudget(new BigDecimal("1000000"));

        tripService.updateBudget(7L, new BigDecimal("1000000.00"), "a@test.com");
        verifyNoInteractions(activityService);

        tripService.updateBudget(7L, new BigDecimal("5000000"), "a@test.com");
        verify(activityService).logCoalesced(eq(trip), eq("a@test.com"), eq(TripActivityService.BUDGET_CHANGED),
                eq("TRIP"), eq(7L), any(), eq("5000000"));
    }

    // ------------------------------------------------------------------ AC-ITIN-01: kéo dài / rút ngắn chuyến đi

    @Test
    @DisplayName("TC-ITIN-001 (đơn vị): Kéo dài 3 → 4 ngày thêm ngày 4 trống, giữ id 3 ngày cũ")
    void extendTrip() throws Exception {
        tripService.updateTripInfo(7L, new TripInfoRequest(null, null,
                LocalDate.of(2027, 1, 10), LocalDate.of(2027, 1, 13)), "a@test.com");

        List<TripDay> days = trip.getTripDays().stream().sorted(Comparator.comparing(TripDay::getDayNumber)).toList();
        assertThat(days).hasSize(4);
        assertThat(days).extracting(TripDay::getId).containsExactly(100L, 101L, 102L, null);
        assertThat(days.get(3).getDayDate()).isEqualTo(LocalDate.of(2027, 1, 13));
        assertThat(trip.getEndDate()).isEqualTo(LocalDate.of(2027, 1, 13));
        verify(activityService).log(eq(trip), eq("a@test.com"), eq(TripActivityService.TRIP_INFO_CHANGED),
                eq("TRIP"), eq(7L), any(), eq("ngày đi"));
    }

    @Test
    @DisplayName("TC-ITIN-002/003 (đơn vị): Rút ngắn khi ngày bị bỏ còn địa điểm bị từ chối; ngày trống thì được")
    void shrinkTrip() throws Exception {
        trip.getTripDays().get(2).getDestinations().add(new TripDestination());
        assertThatThrownBy(() -> tripService.updateTripInfo(7L, new TripInfoRequest(null, null,
                LocalDate.of(2027, 1, 10), LocalDate.of(2027, 1, 11)), "a@test.com"))
                .hasMessageStartingWith("Ngày 3 vẫn còn địa điểm");
        trip.getTripDays().get(2).getDestinations().clear();
        tripService.updateTripInfo(7L, new TripInfoRequest(null, null,
                LocalDate.of(2027, 1, 10), LocalDate.of(2027, 1, 11)), "a@test.com");
        assertThat(trip.getTripDays()).hasSize(2);
    }

    @Test
    @DisplayName("TC-ITIN-004/005 (đơn vị): Sửa thông tin: chỉ một ngày, ngày ngược, quá 60 ngày, tên rỗng/256 ký tự")
    void updateInfo_validation() throws Exception {
        String msgBoth = "Vui lòng chọn cả ngày bắt đầu và ngày kết thúc";
        assertThatThrownBy(() -> tripService.updateTripInfo(7L,
                new TripInfoRequest(null, null, LocalDate.of(2027, 1, 10), null), "a@test.com")).hasMessage(msgBoth);
        assertThatThrownBy(() -> tripService.updateTripInfo(7L,
                new TripInfoRequest(null, null, LocalDate.of(2027, 1, 12), LocalDate.of(2027, 1, 10)), "a@test.com"))
                .hasMessage("Ngày kết thúc không được nhỏ hơn ngày bắt đầu");
        assertThatThrownBy(() -> tripService.updateTripInfo(7L,
                new TripInfoRequest(null, null, LocalDate.of(2027, 1, 1), LocalDate.of(2027, 3, 2)), "a@test.com"))
                .hasMessage("Chuyến đi dài tối đa 60 ngày.");
        assertThatThrownBy(() -> tripService.updateTripInfo(7L, new TripInfoRequest(" ", null, null, null), "a@test.com"))
                .hasMessage("Tên chuyến đi không được để trống");
        assertThatThrownBy(() -> tripService.updateTripInfo(7L, new TripInfoRequest("a".repeat(256), null, null, null), "a@test.com"))
                .hasMessage("Tên chuyến đi dài tối đa 255 ký tự");
        assertThatThrownBy(() -> tripService.updateTripInfo(7L, new TripInfoRequest(null, "a".repeat(256), null, null), "a@test.com"))
                .hasMessage("Điểm đến dài tối đa 255 ký tự");
        assertThatThrownBy(() -> tripService.updateTripInfo(7L, null, "a@test.com")).isInstanceOf(Exception.class);
        assertThatThrownBy(() -> tripService.updateTripInfo(7L, new TripInfoRequest("X", null, null, null), "d@test.com"))
                .isInstanceOf(TripAccessException.class);

        Trip saved = tripService.updateTripInfo(7L, new TripInfoRequest(" Huế 2N ", "  ", null, null), "a@test.com");
        assertThat(saved.getTitle()).isEqualTo("Huế 2N");
        assertThat(saved.getDestination()).isNull();
    }

    @Test
    @DisplayName("Ghi chú chuyến đi: lưu mục tùy chỉnh dạng JSON; giới hạn độ dài và số mục")
    void notes() throws Exception {
        Trip saved = tripService.updateNotes(7L, new TripNotesRequest("Mang áo ấm",
                List.of(new TripNotesRequest.Section("Hành lý", "Áo khoác"))), "a@test.com");
        assertThat(saved.getNotes()).isEqualTo("Mang áo ấm");
        assertThat(saved.getNoteSections()).contains("Hành lý");
        assertThatThrownBy(() -> tripService.updateNotes(7L, new TripNotesRequest("x".repeat(20001), null), "a@test.com"))
                .hasMessage("Ghi chú dài tối đa 20.000 ký tự");
        List<TripNotesRequest.Section> many = new ArrayList<>();
        for (int i = 0; i < 31; i++) many.add(new TripNotesRequest.Section("t", "c"));
        assertThatThrownBy(() -> tripService.updateNotes(7L, new TripNotesRequest(null, many), "a@test.com"))
                .hasMessage("Tối đa 30 mục tùy chỉnh");
        assertThatThrownBy(() -> tripService.updateNotes(7L, new TripNotesRequest(null,
                List.of(new TripNotesRequest.Section("t".repeat(201), ""))), "a@test.com"))
                .hasMessage("Tiêu đề mục dài tối đa 200 ký tự");
        Trip cleared = tripService.updateNotes(7L, new TripNotesRequest(" ", List.of()), "a@test.com");
        assertThat(cleared.getNotes()).isNull();
        assertThat(cleared.getNoteSections()).isNull();
    }

    @Test
    @DisplayName("Sao chép chuyến đi: người lạ không sao chép được chuyến PRIVATE")
    void cloneTrip_private() {
        assertThatThrownBy(() -> tripService.cloneTrip(7L, "d@test.com"))
                .hasMessage("Bạn không có quyền sao chép chuyến đi này");
        verify(tripCloneService, never()).copy(any(), any(), any(), any());
        when(tripRepository.findById(404L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> tripService.cloneTrip(404L, "a@test.com")).isInstanceOf(Exception.class);
        verify(userRepository, never()).findByEmail(eq("x"));
        when(userRepository.findByEmail(anyString())).thenReturn(Optional.empty());
        assertThatThrownBy(() -> tripService.cloneTrip(7L, "ghost@test.com")).isInstanceOf(Exception.class);
    }
}
