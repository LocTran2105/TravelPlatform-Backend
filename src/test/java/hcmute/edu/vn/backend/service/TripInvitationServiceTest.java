package hcmute.edu.vn.backend.service;

import hcmute.edu.vn.backend.dto.InvitationDtos.InviteRequest;
import hcmute.edu.vn.backend.dto.InvitationDtos.InviteResult;
import hcmute.edu.vn.backend.entity.Trip;
import hcmute.edu.vn.backend.entity.TripInvitation;
import hcmute.edu.vn.backend.entity.TripMember;
import hcmute.edu.vn.backend.entity.User;
import hcmute.edu.vn.backend.repository.TripInvitationRepository;
import hcmute.edu.vn.backend.repository.TripMemberRepository;
import hcmute.edu.vn.backend.repository.TripRepository;
import hcmute.edu.vn.backend.repository.UserRepository;
import hcmute.edu.vn.backend.service.MailService.TripInvitationMail;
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

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Mô-đun MEM – kiểm thử đơn vị TripInvitationService (AC-MEM-01 → AC-MEM-03).
 * TC-MEM-006, 007 (giới hạn 20 email), TC-MEM-014 (gửi lại sau 60 giây), TC-MEM-024 (hết hạn),
 * TC-MEM-025 (chấp nhận bằng tài khoản khác email).
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class TripInvitationServiceTest {

    @Mock TripInvitationRepository invitationRepository;
    @Mock TripMemberRepository memberRepository;
    @Mock TripRepository tripRepository;
    @Mock UserRepository userRepository;
    @Mock MailService mailService;
    @Mock TripActivityService activityService;

    TripInvitationService service;

    private User owner;
    private Trip trip;

    @BeforeEach
    void setUp() {
        service = new TripInvitationService(invitationRepository, memberRepository, tripRepository,
                userRepository, mailService, activityService, 7);
        owner = user(1L, "owner@example.com", "Chủ chuyến");
        trip = new Trip();
        trip.setId(7L);
        trip.setUser(owner);
        trip.setTitle("Đà Lạt");
        when(tripRepository.findById(7L)).thenReturn(Optional.of(trip));
        when(invitationRepository.save(any(TripInvitation.class))).thenAnswer(inv -> inv.getArgument(0));
        when(memberRepository.save(any(TripMember.class))).thenAnswer(inv -> inv.getArgument(0));
        when(memberRepository.findByTripIdAndUserId(anyLong(), anyLong())).thenReturn(Optional.empty());
    }

    private static User user(Long id, String email, String name) {
        User u = new User();
        u.setId(id);
        u.setEmail(email);
        u.setFullName(name);
        u.setStatus("ACTIVE");
        return u;
    }

    private TripInvitation pending(Long id, String email, String role) {
        TripInvitation inv = new TripInvitation();
        inv.setId(id);
        inv.setTrip(trip);
        inv.setEmail(email);
        inv.setRole(role);
        inv.setStatus("PENDING");
        inv.setInvitedBy(owner);
        inv.setTokenHash(TripInvitationService.hash("old-token"));
        inv.setExpiresAt(LocalDateTime.now().plusDays(7));
        inv.setLastSentAt(LocalDateTime.now().minusMinutes(5));
        inv.setSendCount(1);
        when(invitationRepository.findByIdForUpdate(id)).thenReturn(Optional.of(inv));
        return inv;
    }

    private static List<String> emails(int n) {
        return IntStream.rangeClosed(1, n).mapToObj(i -> "Friend" + i + "@Example.com").toList();
    }

    // ------------------------------------------------------------------ AC-MEM-01

    @Test
    @DisplayName("TC-MEM-006: Mời đúng 20 email một lần được chấp nhận (chuẩn hóa chữ thường)")
    void twentyEmails_areAccepted() {
        List<String> result = service.prepareEmails(emails(20), owner);
        assertThat(result).hasSize(20).allMatch(e -> e.equals(e.toLowerCase()));
    }

    @Test
    @DisplayName("TC-MEM-007: Mời 21 email một lần bị từ chối 400")
    void twentyOneEmails_areRejected() {
        assertThatThrownBy(() -> service.prepareEmails(emails(21), owner))
                .isInstanceOf(InvitationException.class)
                .hasMessage("Mỗi lần chỉ mời được tối đa 20 người.")
                .extracting(e -> ((InvitationException) e).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    @DisplayName("Email trùng, rỗng, của chính người mời bị bỏ; email sai định dạng bị từ chối")
    void prepareEmails_normalizes() {
        List<String> raw = new ArrayList<>(List.of(" B@example.com", "b@example.com", "", "OWNER@example.com"));
        raw.add(null);
        assertThat(service.prepareEmails(raw, owner)).containsExactly("b@example.com");
        assertThat(service.prepareEmails(null, owner)).isEmpty();
        assertThatThrownBy(() -> service.prepareEmails(List.of("abc@"), owner))
                .hasMessage("Email không hợp lệ: abc@");
    }

    @Test
    @DisplayName("TC-MEM-001/002 (đơn vị): Mời tạo lời mời PENDING hạn 7 ngày, gửi email; người đang chờ bị bỏ qua")
    void invite_createsPending_andSkipsDuplicates() {
        when(invitationRepository.findFirstByTripIdAndEmailAndStatus(7L, "dup@example.com", "PENDING"))
                .thenReturn(Optional.of(new TripInvitation()));

        InviteResult result = service.inviteByOwner(7L, "owner@example.com",
                new InviteRequest(List.of("b@example.com", "dup@example.com"), null, "viewer"));

        assertThat(result.invited()).hasSize(1);
        assertThat(result.invited().get(0).status()).isEqualTo("PENDING");
        assertThat(result.invited().get(0).role()).isEqualTo("VIEWER");
        assertThat(result.invited().get(0).expiresAt())
                .isCloseTo(LocalDateTime.now().plusDays(7), within(5, java.time.temporal.ChronoUnit.SECONDS));
        assertThat(result.skipped()).containsExactly("dup@example.com");
        verify(mailService).sendTripInvitation(any(TripInvitationMail.class));
        verify(memberRepository, never()).save(any());   // chưa là thành viên
    }

    @Test
    @DisplayName("TC-MEM-004/005/009 (đơn vị): Vai trò sai, danh sách rỗng, người không phải chủ bị từ chối")
    void invite_rejections() {
        assertThatThrownBy(() -> service.inviteByOwner(7L, "owner@example.com",
                new InviteRequest(List.of("b@example.com"), null, "OWNER")))
                .hasMessage("Quyền không hợp lệ (chỉ EDITOR hoặc VIEWER).");
        assertThatThrownBy(() -> service.inviteByOwner(7L, "owner@example.com",
                new InviteRequest(List.of(), null, "EDITOR")))
                .hasMessageContaining("ít nhất một người");
        assertThatThrownBy(() -> service.inviteByOwner(7L, "editor@example.com",
                new InviteRequest(List.of("b@example.com"), null, "EDITOR")))
                .extracting(e -> ((InvitationException) e).getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    @DisplayName("Quá 20 lời mời đang chờ hoặc 30 lời mời/giờ bị từ chối")
    void invite_limits() {
        when(invitationRepository.countByTripIdAndStatus(7L, "PENDING")).thenReturn(20L);
        assertThatThrownBy(() -> service.invite(trip, owner, List.of("x@example.com"), "EDITOR"))
                .hasMessageContaining("quá nhiều lời mời đang chờ");
        when(invitationRepository.countByInvitedByIdAndLastSentAtAfter(eq(1L), any())).thenReturn(30L);
        assertThatThrownBy(() -> service.invite(trip, owner, List.of("x@example.com"), "EDITOR"))
                .extracting(e -> ((InvitationException) e).getStatus()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
    }

    // ------------------------------------------------------------------ AC-MEM-02

    @Test
    @DisplayName("TC-MEM-014: Gửi lại sau đúng 60 giây: token mới, sendCount + 1, gia hạn 7 ngày")
    void resendAfter60s_rotatesToken() {
        TripInvitation inv = pending(50L, "b@example.com", "EDITOR");
        inv.setLastSentAt(LocalDateTime.now().minusSeconds(60));
        String oldHash = inv.getTokenHash();

        service.resend(7L, 50L, "owner@example.com");

        assertThat(inv.getTokenHash()).isNotEqualTo(oldHash).hasSize(64);
        assertThat(inv.getSendCount()).isEqualTo(2);
        assertThat(inv.getExpiresAt()).isCloseTo(LocalDateTime.now().plusDays(7), within(5, java.time.temporal.ChronoUnit.SECONDS));
        ArgumentCaptor<TripInvitationMail> mail = ArgumentCaptor.forClass(TripInvitationMail.class);
        verify(mailService).sendTripInvitation(mail.capture());
        // Token gửi trong email mới khớp với bản băm mới; token cũ không còn khớp
        assertThat(TripInvitationService.hash(mail.getValue().token())).isEqualTo(inv.getTokenHash());
    }

    @Test
    @DisplayName("TC-MEM-013 (đơn vị): Gửi lại khi mới 59 giây bị từ chối 429")
    void resendTooSoon_isRejected() {
        TripInvitation inv = pending(51L, "b@example.com", "EDITOR");
        inv.setLastSentAt(LocalDateTime.now().minusSeconds(59));
        assertThatThrownBy(() -> service.resend(7L, 51L, "owner@example.com"))
                .extracting(e -> ((InvitationException) e).getStatus()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
    }

    @Test
    @DisplayName("TC-MEM-012/015 (đơn vị): Thu hồi lời mời; người không phải chủ hoặc lời mời của chuyến khác bị từ chối")
    void revoke() {
        TripInvitation inv = pending(52L, "d@example.com", "EDITOR");
        assertThatThrownBy(() -> service.revoke(7L, 52L, "b@example.com"))
                .extracting(e -> ((InvitationException) e).getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThatThrownBy(() -> service.revoke(8L, 52L, "owner@example.com"))
                .extracting(e -> ((InvitationException) e).getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
        service.revoke(7L, 52L, "owner@example.com");
        assertThat(inv.getStatus()).isEqualTo("REVOKED");
        inv.setStatus("ACCEPTED");
        assertThatThrownBy(() -> service.revoke(7L, 52L, "owner@example.com"))
                .extracting(e -> ((InvitationException) e).getStatus()).isEqualTo(HttpStatus.CONFLICT);
    }

    // ------------------------------------------------------------------ AC-MEM-03

    @Test
    @DisplayName("TC-MEM-024: Chấp nhận lời mời vừa hết hạn 1 giây trước bị từ chối 410")
    void expiredInvitation_isGone() {
        TripInvitation inv = pending(60L, "b@example.com", "EDITOR");
        inv.setExpiresAt(LocalDateTime.now().minusSeconds(1));
        when(userRepository.findByEmail("b@example.com")).thenReturn(Optional.of(user(2L, "b@example.com", "B")));

        assertThatThrownBy(() -> service.acceptById(60L, "b@example.com"))
                .hasMessageContaining("hết hạn")
                .extracting(e -> ((InvitationException) e).getStatus()).isEqualTo(HttpStatus.GONE);
        verify(memberRepository, never()).save(any());
    }

    @Test
    @DisplayName("TC-MEM-025: Chấp nhận bằng token với tài khoản khác email bị từ chối 403, email được che")
    void otherAccountByToken_isForbidden() {
        TripInvitation inv = pending(61L, "b@example.com", "EDITOR");
        when(invitationRepository.findByTokenHashForUpdate(TripInvitationService.hash("tok-61"))).thenReturn(Optional.of(inv));
        when(userRepository.findByEmail("c@example.com")).thenReturn(Optional.of(user(3L, "c@example.com", "C")));

        assertThatThrownBy(() -> service.accept("tok-61", "c@example.com"))
                .hasMessageContaining("b***@example.com")
                .extracting(e -> ((InvitationException) e).getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    @DisplayName("TC-MEM-017/018 (đơn vị): Chấp nhận tạo thành viên đúng vai trò; VIEWER không tính vào memberCount")
    void accept_createsMember() {
        pending(62L, "b@example.com", "VIEWER");
        when(userRepository.findByEmail("b@example.com")).thenReturn(Optional.of(user(2L, "b@example.com", "B")));
        when(memberRepository.countByTripIdAndStatusAndRoleNot(7L, "ACCEPTED", "VIEWER")).thenReturn(1L);
        when(memberRepository.findByTripIdAndUserId(7L, 1L)).thenReturn(Optional.of(acceptedOwnerRow()));

        var result = service.acceptById(62L, "b@example.com");

        assertThat(result.status()).isEqualTo("ACCEPTED");
        ArgumentCaptor<TripMember> member = ArgumentCaptor.forClass(TripMember.class);
        verify(memberRepository).save(member.capture());
        assertThat(member.getValue().getRole()).isEqualTo("VIEWER");
        assertThat(trip.getMemberCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("TC-MEM-019/020/021 (đơn vị): Từ chối, chấp nhận sau khi từ chối, chấp nhận lời mời người khác")
    void decline_thenAccept_andWrongRecipient() {
        TripInvitation inv = pending(63L, "e@example.com", "EDITOR");
        when(userRepository.findByEmail("e@example.com")).thenReturn(Optional.of(user(5L, "e@example.com", "E")));
        when(userRepository.findByEmail("d@example.com")).thenReturn(Optional.of(user(4L, "d@example.com", "D")));

        assertThatThrownBy(() -> service.acceptById(63L, "d@example.com"))
                .extracting(e -> ((InvitationException) e).getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(service.declineById(63L, "e@example.com").status()).isEqualTo("DECLINED");
        assertThat(inv.getStatus()).isEqualTo("DECLINED");
        assertThat(service.declineById(63L, "e@example.com").status()).isEqualTo("DECLINED"); // idempotent
        assertThatThrownBy(() -> service.acceptById(63L, "e@example.com"))
                .extracting(e -> ((InvitationException) e).getStatus()).isEqualTo(HttpStatus.GONE);
        inv.setStatus("REVOKED");
        assertThatThrownBy(() -> service.acceptById(63L, "e@example.com"))
                .hasMessage("Lời mời này đã bị thu hồi.");
    }

    @Test
    @DisplayName("TC-MEM-022/023 (đơn vị): Xem trước che email; token sai 404")
    void preview() {
        TripInvitation inv = pending(64L, "user.b@example.com", "EDITOR");
        when(invitationRepository.findByTokenHashWithTrip(TripInvitationService.hash("tok-64"))).thenReturn(Optional.of(inv));
        assertThat(service.preview("tok-64").maskedEmail()).isEqualTo("u***@example.com");
        assertThatThrownBy(() -> service.preview("khong-ton-tai"))
                .extracting(e -> ((InvitationException) e).getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThatThrownBy(() -> service.preview(" "))
                .extracting(e -> ((InvitationException) e).getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    @DisplayName("Danh sách lời mời của chuyến: người ngoài 403 (TC-MEM-011 đơn vị)")
    void listForTrip_outsider() {
        when(memberRepository.existsByTripIdAndUserEmailIgnoreCaseAndStatus(7L, "d@example.com", "ACCEPTED")).thenReturn(false);
        assertThatThrownBy(() -> service.listForTrip(7L, "d@example.com"))
                .extracting(e -> ((InvitationException) e).getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
        when(invitationRepository.findPendingByTripId(7L)).thenReturn(List.of());
        assertThat(service.listForTrip(7L, "owner@example.com")).isEmpty();
    }

    @Test
    @DisplayName("maskEmail che phần trước @")
    void maskEmail() {
        assertThat(TripInvitationService.maskEmail("abc@x.com")).isEqualTo("a***@x.com");
        assertThat(TripInvitationService.maskEmail("nope")).isEqualTo("***");
        assertThat(TripInvitationService.maskEmail(null)).isEmpty();
        assertThat(TripInvitationService.newToken()).hasSizeGreaterThanOrEqualTo(43);
        verify(invitationRepository, never()).findByTokenHashWithTrip(anyString());
    }

    private TripMember acceptedOwnerRow() {
        TripMember m = new TripMember();
        m.setUser(owner);
        m.setTrip(trip);
        m.setRole("OWNER");
        m.setStatus("ACCEPTED");
        return m;
    }
}
