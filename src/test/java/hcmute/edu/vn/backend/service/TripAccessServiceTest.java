package hcmute.edu.vn.backend.service;

import hcmute.edu.vn.backend.entity.Trip;
import hcmute.edu.vn.backend.entity.TripDay;
import hcmute.edu.vn.backend.entity.TripDestination;
import hcmute.edu.vn.backend.entity.TripMember;
import hcmute.edu.vn.backend.entity.User;
import hcmute.edu.vn.backend.repository.TripDayRepository;
import hcmute.edu.vn.backend.repository.TripDestinationRepository;
import hcmute.edu.vn.backend.repository.TripMemberRepository;
import hcmute.edu.vn.backend.repository.TripRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.http.HttpStatus;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

/**
 * TripAccessService – nơi duy nhất quyết định ai được sửa chuyến đi (dùng chung cho TRIP, ITIN, MEM).
 * Bảng quyết định vai trò × thao tác: TC-ITIN-008/009, TC-MEM-040 (VIEWER không sửa được), TC-NFR-004 (IDOR).
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class TripAccessServiceTest {

    @Mock TripRepository tripRepository;
    @Mock TripMemberRepository memberRepository;
    @Mock TripDayRepository tripDayRepository;
    @Mock TripDestinationRepository tripDestinationRepository;

    TripAccessService access;
    Trip trip;

    @BeforeEach
    void setUp() {
        access = new TripAccessService(tripRepository, memberRepository, tripDayRepository, tripDestinationRepository);
        User owner = new User();
        owner.setId(1L);
        owner.setEmail("a@test.com");
        trip = new Trip();
        trip.setId(7L);
        trip.setUser(owner);
        when(tripRepository.findById(7L)).thenReturn(Optional.of(trip));
        when(tripRepository.findById(404L)).thenReturn(Optional.empty());
        when(memberRepository.findByTripIdAndUserEmailIgnoreCaseAndStatus(anyLong(), anyString(), eq("ACCEPTED")))
                .thenReturn(Optional.empty());
        member("editor@test.com", "EDITOR");
        member("legacy@test.com", "MEMBER");
        member("viewer@test.com", "VIEWER");

        TripDay day = new TripDay();
        day.setId(100L);
        day.setTrip(trip);
        when(tripDayRepository.findById(100L)).thenReturn(Optional.of(day));
        TripDestination dest = new TripDestination();
        dest.setId(500L);
        dest.setTripDay(day);
        when(tripDestinationRepository.findById(500L)).thenReturn(Optional.of(dest));
    }

    private void member(String email, String role) {
        TripMember m = new TripMember();
        m.setRole(role);
        m.setStatus("ACCEPTED");
        when(memberRepository.findByTripIdAndUserEmailIgnoreCaseAndStatus(7L, email, "ACCEPTED")).thenReturn(Optional.of(m));
    }

    @ParameterizedTest(name = "roleOf({0}) = {1}")
    @CsvSource(value = {
            "a@test.com, OWNER",
            "A@TEST.COM, OWNER",
            "editor@test.com, EDITOR",
            "legacy@test.com, EDITOR",
            "viewer@test.com, VIEWER",
            "d@test.com, NULL",
            "NULL, NULL"
    }, nullValues = "NULL")
    @DisplayName("Vai trò theo email: MEMBER cũ được coi là EDITOR; người ngoài / khách = null")
    void roleOf(String email, String expected) {
        assertThat(access.roleOf(trip, email)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "requireEdit({0}) → {1}")
    @CsvSource(value = {
            "a@test.com, ALLOW",
            "editor@test.com, ALLOW",
            "legacy@test.com, ALLOW",
            "viewer@test.com, 'Bạn chỉ có quyền xem chuyến đi này, không thể chỉnh sửa.'",
            "d@test.com, Bạn không phải thành viên của chuyến đi này"
    })
    @DisplayName("TC-ITIN-008/009, TC-MEM-040, TC-NFR-004 (đơn vị): Bảng quyết định quyền sửa")
    void requireEdit(String email, String expected) {
        if ("ALLOW".equals(expected)) {
            assertThat(access.requireEdit(7L, email)).isSameAs(trip);
            assertThat(access.requireEditByDay(100L, email)).isSameAs(trip);
            assertThat(access.requireEditByDestination(500L, email)).isSameAs(trip);
        } else {
            assertThatThrownBy(() -> access.requireEdit(7L, email))
                    .isInstanceOf(TripAccessException.class)
                    .hasMessageStartingWith(expected)
                    .extracting(e -> ((TripAccessException) e).getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
            assertThatThrownBy(() -> access.requireEditByDay(100L, email)).isInstanceOf(TripAccessException.class);
            assertThatThrownBy(() -> access.requireEditByDestination(500L, email)).isInstanceOf(TripAccessException.class);
        }
    }

    @Test
    @DisplayName("Thành viên (kể cả VIEWER) xem được dữ liệu nội bộ; người ngoài 403")
    void requireMember() {
        assertThat(access.requireMember(7L, "viewer@test.com")).isSameAs(trip);
        assertThat(access.requireMember(7L, "a@test.com")).isSameAs(trip);
        assertThatThrownBy(() -> access.requireMember(7L, "d@test.com"))
                .extracting(e -> ((TripAccessException) e).getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    @DisplayName("Chuyến đi / ngày / địa điểm không tồn tại → 404")
    void notFound() {
        when(tripDayRepository.findById(999L)).thenReturn(Optional.empty());
        when(tripDestinationRepository.findById(999L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> access.requireEdit(404L, "a@test.com"))
                .extracting(e -> ((TripAccessException) e).getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThatThrownBy(() -> access.requireMember(404L, "a@test.com"))
                .hasMessage("Không tìm thấy chuyến đi");
        assertThatThrownBy(() -> access.requireEditByDay(999L, "a@test.com"))
                .hasMessage("Không tìm thấy ngày trong lịch trình");
        assertThatThrownBy(() -> access.requireEditByDestination(999L, "a@test.com"))
                .hasMessage("Không tìm thấy địa điểm trong lịch trình");
    }
}
