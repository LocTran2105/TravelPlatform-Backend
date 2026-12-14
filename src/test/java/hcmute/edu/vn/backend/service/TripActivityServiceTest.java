package hcmute.edu.vn.backend.service;

import hcmute.edu.vn.backend.dto.ActivityDtos.ActivityPage;
import hcmute.edu.vn.backend.entity.Trip;
import hcmute.edu.vn.backend.entity.TripActivity;
import hcmute.edu.vn.backend.entity.User;
import hcmute.edu.vn.backend.repository.TripActivityRepository;
import hcmute.edu.vn.backend.repository.TripRepository;
import hcmute.edu.vn.backend.repository.UserRepository;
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
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Mô-đun MEM – kiểm thử đơn vị TripActivityService.list (xem lịch sử thao tác, AC-MEM-07, UC_37).
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class TripActivityServiceTest {

    private static final Long TRIP_ID = 7L;

    @Mock TripActivityRepository activityRepository;
    @Mock UserRepository userRepository;
    @Mock TripRepository tripRepository;
    @Mock TripAccessService accessService;

    @InjectMocks TripActivityService service;

    private Trip trip;

    @BeforeEach
    void setUp() {
        trip = new Trip();
        trip.setId(TRIP_ID);
        when(tripRepository.findById(TRIP_ID)).thenReturn(Optional.of(trip));
        when(accessService.roleOf(trip, "owner@test.com")).thenReturn("OWNER");
        when(accessService.roleOf(trip, "editor@test.com")).thenReturn("EDITOR");
        when(accessService.roleOf(trip, "viewer@test.com")).thenReturn("VIEWER");
        when(accessService.roleOf(trip, "stranger@test.com")).thenReturn(null);
        User actor = new User();
        actor.setId(1L);
        actor.setFullName("Người dùng A");
        actor.setUsername("user_a");
        when(userRepository.findAllById(any())).thenReturn(List.of(actor));
    }

    /** {@code n} dòng lịch sử, id giảm dần từ {@code topId}. */
    private static List<TripActivity> rows(long topId, int n) {
        List<TripActivity> list = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            TripActivity a = new TripActivity();
            a.setId(topId - i);
            a.setTripId(TRIP_ID);
            a.setActorId(1L);
            a.setAction(TripActivityService.STAY_ADDED);
            a.setTargetType("STAY");
            a.setLabel("Khách sạn " + (topId - i));
            a.setCreatedAt(LocalDateTime.of(2027, 1, 1, 8, 0));
            list.add(a);
        }
        return list;
    }

    @Test
    @DisplayName("TC-MEM-053 (đơn vị): Chủ và người chỉnh sửa xem lịch sử, mới nhất trước, kèm tên người thực hiện")
    void ownerAndEditor_seeHistoryNewestFirst() {
        when(activityRepository.findByTripIdOrderByIdDesc(eq(TRIP_ID), any(Pageable.class))).thenReturn(rows(30, 3));

        for (String email : List.of("owner@test.com", "editor@test.com")) {
            ActivityPage page = service.list(TRIP_ID, email, null, null);
            assertThat(page.items()).extracting("id").containsExactly(30L, 29L, 28L);
            assertThat(page.items().get(0).actorName()).isEqualTo("Người dùng A");
            assertThat(page.items().get(0).action()).isEqualTo("STAY_ADDED");
            assertThat(page.nextBefore()).isNull();
        }
    }

    @Test
    @DisplayName("TC-MEM-054 (đơn vị): Người chỉ xem (VIEWER) xem lịch sử → 403")
    void viewer_isForbidden() {
        assertThatThrownBy(() -> service.list(TRIP_ID, "viewer@test.com", null, null))
                .isInstanceOf(TripAccessException.class)
                .hasMessage("Chỉ chủ chuyến đi và người chỉnh sửa mới xem được lịch sử thao tác.")
                .extracting("status").isEqualTo(HttpStatus.FORBIDDEN);
        verify(activityRepository, never()).findByTripIdOrderByIdDesc(anyLong(), any());
    }

    @Test
    @DisplayName("TC-MEM-055: Người ngoài chuyến đi → 403; chuyến đi không tồn tại → 404")
    void strangerAndMissingTrip() {
        assertThatThrownBy(() -> service.list(TRIP_ID, "stranger@test.com", null, null))
                .extracting("status").isEqualTo(HttpStatus.FORBIDDEN);
        when(tripRepository.findById(404L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.list(404L, "owner@test.com", null, null))
                .hasMessage("Không tìm thấy chuyến đi").extracting("status").isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    @DisplayName("TC-MEM-056: Cỡ trang: mặc định 20; size = 0 → 1; size = 100 → 50 (lấy dư 1 dòng để biết còn trang sau)")
    void pageSize_isClamped() {
        when(activityRepository.findByTripIdOrderByIdDesc(eq(TRIP_ID), any(Pageable.class))).thenReturn(List.of());
        ArgumentCaptor<Pageable> pages = ArgumentCaptor.forClass(Pageable.class);

        service.list(TRIP_ID, "owner@test.com", null, null);
        service.list(TRIP_ID, "owner@test.com", null, 0);
        service.list(TRIP_ID, "owner@test.com", null, 100);

        verify(activityRepository, org.mockito.Mockito.times(3)).findByTripIdOrderByIdDesc(eq(TRIP_ID), pages.capture());
        assertThat(pages.getAllValues()).extracting(Pageable::getPageSize).containsExactly(21, 2, 51);
    }

    @Test
    @DisplayName("TC-MEM-057: Phân trang theo con trỏ: trang đầu trả nextBefore; gọi với before trả trang tiếp theo")
    void cursorPaging() {
        when(activityRepository.findByTripIdOrderByIdDesc(eq(TRIP_ID), any(Pageable.class))).thenReturn(rows(30, 3));
        ActivityPage first = service.list(TRIP_ID, "owner@test.com", null, 2);
        assertThat(first.items()).extracting("id").containsExactly(30L, 29L);
        assertThat(first.nextBefore()).isEqualTo(29L);

        when(activityRepository.findByTripIdAndIdLessThanOrderByIdDesc(eq(TRIP_ID), eq(29L), any(Pageable.class)))
                .thenReturn(rows(28, 1));
        ActivityPage second = service.list(TRIP_ID, "owner@test.com", 29L, 2);
        assertThat(second.items()).extracting("id").containsExactly(28L);
        assertThat(second.nextBefore()).isNull();
    }
}
