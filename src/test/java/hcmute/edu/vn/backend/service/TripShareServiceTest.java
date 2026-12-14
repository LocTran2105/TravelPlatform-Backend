package hcmute.edu.vn.backend.service;

import hcmute.edu.vn.backend.dto.ShareDtos.JoinResult;
import hcmute.edu.vn.backend.dto.ShareDtos.MemberInfo;
import hcmute.edu.vn.backend.entity.Trip;
import hcmute.edu.vn.backend.entity.TripMember;
import hcmute.edu.vn.backend.entity.TripShareLink;
import hcmute.edu.vn.backend.entity.User;
import hcmute.edu.vn.backend.repository.TripMemberRepository;
import hcmute.edu.vn.backend.repository.TripRepository;
import hcmute.edu.vn.backend.repository.TripShareLinkRepository;
import hcmute.edu.vn.backend.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.http.HttpStatus;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Mô-đun MEM – kiểm thử đơn vị TripShareService (AC-MEM-04 → AC-MEM-06).
 * TC-MEM-042 (chủ dùng link của chính mình), TC-MEM-049 (không đổi/xóa được dòng OWNER).
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class TripShareServiceTest {

    @Mock TripShareLinkRepository linkRepository;
    @Mock TripMemberRepository memberRepository;
    @Mock TripRepository tripRepository;
    @Mock UserRepository userRepository;
    @Mock TripInvitationService invitationService;
    @Mock TripActivityService activityService;

    TripShareService service;

    private User owner;
    private User userB;
    private Trip trip;

    @BeforeEach
    void setUp() {
        service = new TripShareService(linkRepository, memberRepository, tripRepository, userRepository,
                invitationService, activityService);
        owner = user(1L, "a@example.com");
        userB = user(2L, "b@example.com");
        trip = new Trip();
        trip.setId(7L);
        trip.setUser(owner);
        trip.setTitle("Đà Lạt");
        when(tripRepository.findById(7L)).thenReturn(Optional.of(trip));
        when(userRepository.findByEmail("a@example.com")).thenReturn(Optional.of(owner));
        when(userRepository.findByEmail("b@example.com")).thenReturn(Optional.of(userB));
        when(memberRepository.findByTripIdAndUserId(anyLong(), anyLong())).thenReturn(Optional.empty());
        when(memberRepository.save(any(TripMember.class))).thenAnswer(inv -> inv.getArgument(0));
        when(linkRepository.save(any(TripShareLink.class))).thenAnswer(inv -> inv.getArgument(0));
        when(linkRepository.findByTripIdAndRole(anyLong(), anyString())).thenReturn(Optional.empty());
        link("view-tok", "VIEWER");
        link("edit-tok", "EDITOR");
    }

    private static User user(Long id, String email) {
        User u = new User();
        u.setId(id);
        u.setEmail(email);
        u.setFullName("U" + id);
        u.setStatus("ACTIVE");
        return u;
    }

    private TripShareLink link(String token, String role) {
        TripShareLink l = new TripShareLink();
        l.setTrip(trip);
        l.setRole(role);
        l.setToken(token);
        when(linkRepository.findByTokenWithTrip(token)).thenReturn(Optional.of(l));
        return l;
    }

    private TripMember member(Long id, User u, String role, String status) {
        TripMember m = new TripMember();
        m.setId(id);
        m.setTrip(trip);
        m.setUser(u);
        m.setRole(role);
        m.setStatus(status);
        when(memberRepository.findById(id)).thenReturn(Optional.of(m));
        when(memberRepository.findByTripIdAndUserId(7L, u.getId())).thenReturn(Optional.of(m));
        return m;
    }

    // ------------------------------------------------------------------ AC-MEM-04

    @Test
    @DisplayName("TC-MEM-027/028 (đơn vị): Chủ lấy 2 link (tạo lần đầu); đặt lại link VIEWER đổi token")
    void links() {
        var links = service.getLinks(7L, "a@example.com");
        assertThat(links.editorToken()).isNotBlank();
        assertThat(links.viewerToken()).isNotBlank().isNotEqualTo(links.editorToken());

        TripShareLink viewer = new TripShareLink();
        viewer.setTrip(trip);
        viewer.setRole("VIEWER");
        viewer.setToken("old");
        when(linkRepository.findByTripIdAndRole(7L, "VIEWER")).thenReturn(Optional.of(viewer));
        service.resetLink(7L, "viewer", "a@example.com");
        assertThat(viewer.getToken()).isNotEqualTo("old").hasSizeGreaterThanOrEqualTo(43);

        assertThatThrownBy(() -> service.getLinks(7L, "b@example.com"))
                .extracting(e -> ((InvitationException) e).getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThatThrownBy(() -> service.resetLink(7L, "OWNER", "a@example.com"))
                .extracting(e -> ((InvitationException) e).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    @DisplayName("TC-MEM-031/032 (đơn vị): Xem trước link; token sai/rỗng/quá dài → 404")
    void preview() {
        assertThat(service.preview("view-tok").role()).isEqualTo("VIEWER");
        when(linkRepository.findByTokenWithTrip("bad")).thenReturn(Optional.empty());
        for (String bad : new String[]{"bad", " ", null, "x".repeat(101)}) {
            assertThatThrownBy(() -> service.preview(bad))
                    .extracting(e -> ((InvitationException) e).getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
        }
    }

    // ------------------------------------------------------------------ AC-MEM-05

    @Test
    @DisplayName("TC-MEM-042: Chủ dùng link của chính chuyến mình → OWNER, không tạo thành viên")
    void ownerJoinsOwnLink() {
        JoinResult result = service.join("view-tok", "a@example.com");
        assertThat(result.role()).isEqualTo("OWNER");
        assertThat(result.status()).isEqualTo("OWNER");
        verify(memberRepository, never()).save(any());
    }

    @Test
    @DisplayName("TC-MEM-033/034 (đơn vị): Tham gia link VIEWER tạo thành viên VIEWER; bấm lại không tạo trùng")
    void join_viewer_thenAgain() {
        JoinResult first = service.join("view-tok", "b@example.com");
        assertThat(first.role()).isEqualTo("VIEWER");
        assertThat(first.status()).isEqualTo("JOINED");
        ArgumentCaptor<TripMember> saved = ArgumentCaptor.forClass(TripMember.class);
        verify(memberRepository).save(saved.capture());
        assertThat(saved.getValue().getStatus()).isEqualTo("ACCEPTED");

        member(9L, userB, "VIEWER", "ACCEPTED");
        JoinResult again = service.join("view-tok", "b@example.com");
        assertThat(again.status()).isEqualTo("ALREADY");
        assertThat(again.role()).isEqualTo("VIEWER");
    }

    @Test
    @DisplayName("TC-MEM-036/037 (đơn vị): Link EDITOR nâng VIEWER lên EDITOR; link VIEWER không hạ EDITOR")
    void join_upgradeOnly() {
        TripMember m = member(9L, userB, "VIEWER", "ACCEPTED");
        assertThat(service.join("edit-tok", "b@example.com").role()).isEqualTo("EDITOR");
        assertThat(m.getRole()).isEqualTo("EDITOR");
        assertThat(service.join("view-tok", "b@example.com").role()).isEqualTo("EDITOR");
        assertThat(m.getRole()).isEqualTo("EDITOR");
    }

    @Test
    @DisplayName("TC-MEM-038/039 (đơn vị): Người bị xóa không vào lại bằng link (403); người đã rời vào lại được")
    void join_removedAndLeft() {
        TripMember m = member(9L, userB, "EDITOR", "REMOVED");
        assertThatThrownBy(() -> service.join("edit-tok", "b@example.com"))
                .extracting(e -> ((InvitationException) e).getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
        m.setStatus("LEFT");
        JoinResult r = service.join("view-tok", "b@example.com");
        assertThat(r.status()).isEqualTo("JOINED");
        assertThat(m.getStatus()).isEqualTo("ACCEPTED");
        assertThat(m.getRole()).isEqualTo("VIEWER");
    }

    @Test
    @DisplayName("Chuyến đi đủ 200 thành viên → 409; chưa đăng nhập → 401")
    void join_capacityAndAuth() {
        when(memberRepository.countByTripIdAndStatus(7L, "ACCEPTED")).thenReturn(200L);
        assertThatThrownBy(() -> service.join("view-tok", "b@example.com"))
                .extracting(e -> ((InvitationException) e).getStatus()).isEqualTo(HttpStatus.CONFLICT);
        assertThatThrownBy(() -> service.join("view-tok", null))
                .extracting(e -> ((InvitationException) e).getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThatThrownBy(() -> service.join("view-tok", "ghost@example.com"))
                .extracting(e -> ((InvitationException) e).getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    // ------------------------------------------------------------------ AC-MEM-06

    @Test
    @DisplayName("TC-MEM-049: Đổi vai trò / xóa dòng OWNER của chủ bị từ chối 400")
    void ownerRow_cannotBeChanged() {
        member(5L, owner, "OWNER", "ACCEPTED");
        assertThatThrownBy(() -> service.changeRole(7L, 5L, "VIEWER", "a@example.com"))
                .hasMessage("Không thể thay đổi chủ chuyến đi.")
                .extracting(e -> ((InvitationException) e).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThatThrownBy(() -> service.removeMember(7L, 5L, "a@example.com"))
                .hasMessage("Không thể thay đổi chủ chuyến đi.");
        verify(memberRepository, never()).save(any());
    }

    @Test
    @DisplayName("TC-MEM-043/044/045 (đơn vị): Danh sách thành viên chủ đứng đầu, không lộ email; người ngoài 403")
    void listMembers() {
        TripMember b = member(9L, userB, "MEMBER", "ACCEPTED");
        TripMember ownerRow = member(5L, owner, "OWNER", "ACCEPTED");
        when(memberRepository.findByTripId(7L)).thenReturn(List.of(b, ownerRow));
        when(memberRepository.existsByTripIdAndUserEmail(7L, "b@example.com")).thenReturn(true);

        List<MemberInfo> list = service.listMembers(7L, "b@example.com");
        assertThat(list).hasSize(2);
        assertThat(list.get(0).role()).isEqualTo("OWNER");
        assertThat(list.get(1).role()).isEqualTo("EDITOR");     // MEMBER cũ được tính là EDITOR
        assertThat(list.toString()).doesNotContain("@example.com");

        assertThatThrownBy(() -> service.listMembers(7L, "d@example.com"))
                .extracting(e -> ((InvitationException) e).getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    @DisplayName("TC-MEM-046/047/048 (đơn vị): Chủ đổi vai trò, xóa thành viên (thu hồi lời mời chờ); người khác 403")
    void changeRole_andRemove() {
        TripMember m = member(9L, userB, "EDITOR", "ACCEPTED");
        assertThat(service.changeRole(7L, 9L, "viewer", "a@example.com").role()).isEqualTo("VIEWER");
        assertThatThrownBy(() -> service.changeRole(7L, 9L, "EDITOR", "b@example.com"))
                .extracting(e -> ((InvitationException) e).getStatus()).isEqualTo(HttpStatus.FORBIDDEN);

        service.removeMember(7L, 9L, "a@example.com");
        assertThat(m.getStatus()).isEqualTo("REMOVED");
        verify(invitationService).revokePendingFor(trip, userB);

        // Đã bị xóa thì không tìm thấy nữa
        assertThatThrownBy(() -> service.removeMember(7L, 9L, "a@example.com"))
                .extracting(e -> ((InvitationException) e).getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
        when(memberRepository.findById(99L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.changeRole(7L, 99L, "EDITOR", "a@example.com"))
                .extracting(e -> ((InvitationException) e).getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    @DisplayName("TC-MEM-050/051 (đơn vị): Thành viên tự rời; chủ không rời được (400); đã rời rồi → 404")
    void leave() {
        TripMember m = member(9L, userB, "VIEWER", "ACCEPTED");
        service.leave(7L, "b@example.com");
        assertThat(m.getStatus()).isEqualTo("LEFT");
        assertThatThrownBy(() -> service.leave(7L, "b@example.com"))
                .extracting(e -> ((InvitationException) e).getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThatThrownBy(() -> service.leave(7L, "A@example.com"))
                .extracting(e -> ((InvitationException) e).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
        when(tripRepository.findById(404L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.leave(404L, "b@example.com"))
                .extracting(e -> ((InvitationException) e).getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
    }
}
