package hcmute.edu.vn.backend.service;

import hcmute.edu.vn.backend.dto.TripRequest;
import hcmute.edu.vn.backend.entity.Trip;
import hcmute.edu.vn.backend.entity.TripDay;
import hcmute.edu.vn.backend.entity.User;
import hcmute.edu.vn.backend.repository.FollowRepository;
import hcmute.edu.vn.backend.repository.TripMemberRepository;
import hcmute.edu.vn.backend.repository.TripRepository;
import hcmute.edu.vn.backend.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Mô-đun TRIP – kiểm thử đơn vị TripService.
 * TC-TRIP-005, 006, 008 → 012 (tạo chuyến đi) và TC-TRIP-031, 032 (quyền xem theo chế độ hiển thị).
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class TripServiceTest {

    private static final String OWNER_EMAIL = "owner@test.com";
    private static final String VIEWER_EMAIL = "viewer@test.com";

    @Mock TripRepository tripRepository;
    @Mock UserRepository userRepository;
    @Mock TripMemberRepository tripMemberRepository;
    @Mock FollowRepository followRepository;
    @Mock TripInvitationService invitationService;
    @Mock TripAccessService accessService;
    @Mock TripActivityService activityService;
    @Mock TripCloneService tripCloneService;

    @InjectMocks TripService tripService;

    private User owner;

    @BeforeEach
    void setUp() {
        owner = user(1L, OWNER_EMAIL);
        when(userRepository.findByEmail(OWNER_EMAIL)).thenReturn(Optional.of(owner));
        // save trả lại chính chuyến đi được truyền vào (như CSDL thật trả bản đã lưu)
        when(tripRepository.save(any(Trip.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    // ------------------------------------------------------------------
    // Hỗ trợ
    // ------------------------------------------------------------------

    private static User user(Long id, String email) {
        User u = new User();
        u.setId(id);
        u.setEmail(email);
        return u;
    }

    private static TripRequest request(String title, String destination, LocalDate start, LocalDate end) {
        TripRequest req = new TripRequest();
        req.setTitle(title);
        req.setDestination(destination);
        req.setStartDate(start);
        req.setEndDate(end);
        return req;
    }

    private static List<TripDay> sortedDays(Trip trip) {
        return trip.getTripDays().stream()
                .sorted(Comparator.comparing(TripDay::getDayNumber))
                .toList();
    }

    // ------------------------------------------------------------------
    // AC-TRIP-02: giá trị mặc định khi tạo
    // ------------------------------------------------------------------

    @Test
    @DisplayName("TC-TRIP-005: Để trống tên thì tự đặt “Chuyến đi đến <điểm đến>”")
    void blankTitle_usesDefaultTitle() throws Exception {
        Trip trip = tripService.createTrip(request("   ", "Huế", null, null), OWNER_EMAIL);

        assertThat(trip.getTitle()).isEqualTo("Chuyến đi đến Huế");
    }

    @Test
    @DisplayName("TC-TRIP-006: Không chọn ngày đi thì tạo sẵn 1 ngày mang ngày hôm nay")
    void noDates_createsOneDefaultDay() throws Exception {
        Trip trip = tripService.createTrip(request("Chuyến đi thử", "Huế", null, null), OWNER_EMAIL);

        assertThat(trip.getTripDays()).hasSize(1);
        assertThat(trip.getTripDays().get(0).getDayNumber()).isEqualTo(1);
        assertThat(trip.getTripDays().get(0).getDayDate()).isEqualTo(LocalDate.now());
    }

    @Test
    @DisplayName("Bổ sung AC-TRIP-01/02: Chủ là thành viên OWNER duy nhất, mặc định PRIVATE")
    void newTrip_ownerIsOnlyMember_privateByDefault() throws Exception {
        Trip trip = tripService.createTrip(request("Chuyến đi thử", "Huế", null, null), OWNER_EMAIL);

        assertThat(trip.getMemberCount()).isEqualTo(1);
        assertThat(trip.getMembers()).hasSize(1);
        assertThat(trip.getMembers().get(0).getRole()).isEqualTo("OWNER");
        assertThat(trip.getVisibility()).isEqualTo("PRIVATE");
    }

    // ------------------------------------------------------------------
    // AC-TRIP-03: ràng buộc ngày đi
    // ------------------------------------------------------------------

    @Test
    @DisplayName("TC-TRIP-008: Chuyến đi 5 ngày sinh đúng 5 ngày liên tiếp")
    void fiveDayTrip_createsFiveConsecutiveDays() throws Exception {
        LocalDate start = LocalDate.of(2027, 2, 1);
        Trip trip = tripService.createTrip(request("Đà Lạt", "Đà Lạt", start, LocalDate.of(2027, 2, 5)), OWNER_EMAIL);

        List<TripDay> days = sortedDays(trip);
        assertThat(days).hasSize(5);
        for (int i = 0; i < 5; i++) {
            assertThat(days.get(i).getDayNumber()).isEqualTo(i + 1);
            assertThat(days.get(i).getDayDate()).isEqualTo(start.plusDays(i));
        }
    }

    @Test
    @DisplayName("TC-TRIP-009: Ngày kết thúc trước ngày bắt đầu bị từ chối, không lưu")
    void endBeforeStart_isRejected() {
        TripRequest req = request("Đà Lạt", "Đà Lạt", LocalDate.of(2027, 1, 12), LocalDate.of(2027, 1, 10));

        assertThatThrownBy(() -> tripService.createTrip(req, OWNER_EMAIL))
                .hasMessage("Ngày kết thúc không được nhỏ hơn ngày bắt đầu");
        verify(tripRepository, never()).save(any());
    }

    @Test
    @DisplayName("TC-TRIP-010: Ngày bắt đầu trùng ngày kết thúc (biên dưới) tạo 1 ngày")
    void sameStartAndEnd_createsOneDay() throws Exception {
        LocalDate day = LocalDate.of(2027, 1, 10);
        Trip trip = tripService.createTrip(request("Đà Lạt", "Đà Lạt", day, day), OWNER_EMAIL);

        assertThat(trip.getTripDays()).hasSize(1);
        assertThat(trip.getTripDays().get(0).getDayDate()).isEqualTo(day);
    }

    @Test
    @DisplayName("TC-TRIP-011: Chuyến đi đúng 60 ngày (biên trên) được chấp nhận")
    void sixtyDays_isAccepted() throws Exception {
        // 01/01/2027 → 01/03/2027: 31 + 28 + 1 = 60 ngày
        Trip trip = tripService.createTrip(
                request("Xuyên Việt", "Việt Nam", LocalDate.of(2027, 1, 1), LocalDate.of(2027, 3, 1)), OWNER_EMAIL);

        assertThat(trip.getTripDays()).hasSize(60);
    }

    @Test
    @DisplayName("TC-TRIP-012: Chuyến đi 61 ngày (vượt biên trên) bị từ chối")
    void sixtyOneDays_isRejected() {
        TripRequest req = request("Xuyên Việt", "Việt Nam", LocalDate.of(2027, 1, 1), LocalDate.of(2027, 3, 2));

        assertThatThrownBy(() -> tripService.createTrip(req, OWNER_EMAIL))
                .hasMessage("Chuyến đi dài tối đa 60 ngày.");
        verify(tripRepository, never()).save(any());
    }

    // ------------------------------------------------------------------
    // AC-TRIP-09: quyền xem theo chế độ hiển thị (bảng quyết định)
    //   Người xem: OWNER (chủ), STRANGER (người lạ), FOLLOWER (theo dõi một chiều),
    //              FRIEND (hai bên theo dõi nhau), MEMBER (thành viên chuyến đi), GUEST (khách chưa đăng nhập)
    // ------------------------------------------------------------------

    /** Dựng chuyến đi của owner với chế độ cho trước và người xem theo loại, rồi gọi canView. */
    private boolean canView(String visibility, String viewerType) {
        Trip trip = new Trip();
        trip.setId(10L);
        trip.setUser(owner);
        trip.setVisibility(visibility);

        User viewer = switch (viewerType) {
            case "GUEST" -> null;
            case "OWNER" -> owner;
            default -> user(2L, VIEWER_EMAIL);
        };

        if (viewer != null && viewer != owner) {
            boolean follows = viewerType.equals("FOLLOWER") || viewerType.equals("FRIEND");
            when(followRepository.existsByFollowerAndFollowed(viewer, owner)).thenReturn(follows);
            when(followRepository.existsByFollowerAndFollowed(owner, viewer)).thenReturn(viewerType.equals("FRIEND"));
            when(tripMemberRepository.existsByTripIdAndUserEmail(10L, VIEWER_EMAIL))
                    .thenReturn(viewerType.equals("MEMBER"));
        }
        return tripService.canView(trip, viewer);
    }

    @ParameterizedTest(name = "TC-TRIP-031: {0} – {1} được xem")
    @CsvSource({
            "PUBLIC,    OWNER",
            "FOLLOWERS, OWNER",
            "FRIENDS,   OWNER",
            "PRIVATE,   OWNER",
            "PUBLIC,    STRANGER",
            "PUBLIC,    GUEST",
            "FOLLOWERS, FOLLOWER",
            "FOLLOWERS, FRIEND",
            "FRIENDS,   FRIEND",
            "PRIVATE,   MEMBER",
            "FRIENDS,   MEMBER"
    })
    void allowedViewers_canView(String visibility, String viewerType) {
        assertThat(canView(visibility, viewerType)).isTrue();
    }

    @ParameterizedTest(name = "TC-TRIP-032: {0} – {1} bị từ chối")
    @CsvSource({
            "FOLLOWERS, STRANGER",
            "FOLLOWERS, GUEST",
            "FRIENDS,   STRANGER",
            "FRIENDS,   FOLLOWER",
            "FRIENDS,   GUEST",
            "PRIVATE,   STRANGER",
            "PRIVATE,   FOLLOWER",
            "PRIVATE,   FRIEND",
            "PRIVATE,   GUEST"
    })
    void otherViewers_cannotView(String visibility, String viewerType) {
        assertThat(canView(visibility, viewerType)).isFalse();
    }
}