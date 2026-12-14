package hcmute.edu.vn.backend.MEM;

import hcmute.edu.vn.backend.dto.InvitationDtos.InviteRequest;
import hcmute.edu.vn.backend.dto.ShareDtos.ShareLinks;
import hcmute.edu.vn.backend.dto.SignupRequest;
import hcmute.edu.vn.backend.dto.TripRequest;
import hcmute.edu.vn.backend.service.AuthService;
import hcmute.edu.vn.backend.service.MailService;
import hcmute.edu.vn.backend.service.MailService.TripInvitationMail;
import hcmute.edu.vn.backend.service.TripInvitationService;
import hcmute.edu.vn.backend.service.TripService;
import hcmute.edu.vn.backend.service.TripShareService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * Mô-đun MEM – kiểm thử tích hợp với CSDL MySQL riêng (travelplatform_test).
 * TC-MEM-008 (token lưu dạng băm, email gửi sau commit), TC-MEM-050 (xóa thành viên thu hồi lời mời, giảm memberCount).
 */
@SpringBootTest
@ActiveProfiles("test")
class MemberFlowIntegrationTest {

    /** Giả lập toàn bộ việc gửi email để đọc token thật được gửi đi. */
    @MockitoBean MailService mailService;

    @Autowired AuthService authService;
    @Autowired TripService tripService;
    @Autowired TripInvitationService invitationService;
    @Autowired TripShareService shareService;
    @Autowired JdbcTemplate jdbc;

    private String newUser(String prefix) throws Exception {
        String email = prefix + System.nanoTime() + "@test.com";
        SignupRequest req = new SignupRequest();
        req.setEmail(email);
        req.setPassword("Passw0rd!");
        req.setFullName("Nguoi dung " + prefix);
        authService.registerUser(req);
        return email;
    }

    private Long newTrip(String email) throws Exception {
        TripRequest req = new TripRequest();
        req.setTitle("Chuyen di nhom");
        req.setDestination("Vũng Tàu");
        req.setStartDate(LocalDate.of(2027, 3, 1));
        req.setEndDate(LocalDate.of(2027, 3, 2));
        return tripService.createTrip(req, email).getId();
    }

    private static String sha256(String s) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    @DisplayName("TC-MEM-008: Mời 1 email → 1 dòng PENDING, token_hash 64 hex ≠ token trong email, email gửi đúng 1 lần")
    void invite_storesHashedToken_andMailsOnce() throws Exception {
        String owner = newUser("it.mem.a");
        Long tripId = newTrip(owner);
        String invitee = "it.mem.invitee" + System.nanoTime() + "@test.com";
        clearInvocations(mailService);

        invitationService.inviteByOwner(tripId, owner, new InviteRequest(List.of(invitee), null, "EDITOR"));

        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT status, token_hash, role FROM trip_invitations WHERE trip_id = ?", tripId);
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).get("status")).isEqualTo("PENDING");
        String hash = (String) rows.get(0).get("token_hash");
        assertThat(hash).matches("[0-9a-f]{64}");

        ArgumentCaptor<TripInvitationMail> mail = ArgumentCaptor.forClass(TripInvitationMail.class);
        verify(mailService, times(1)).sendTripInvitation(mail.capture());
        String token = mail.getValue().token();
        assertThat(token).isNotEqualTo(hash);
        assertThat(sha256(token)).isEqualTo(hash);
        assertThat(invitationService.preview(token).status()).isEqualTo("PENDING");
    }

    @Test
    @DisplayName("TC-MEM-050: Chủ xóa thành viên EDITOR → REMOVED, lời mời PENDING khác → REVOKED, memberCount giảm 1")
    void removeMember_revokesPendingInvites_andRecounts() throws Exception {
        String owner = newUser("it.mem.a");
        String editor = newUser("it.mem.b");
        Long tripId = newTrip(owner);

        // Thành viên vẫn còn một lời mời đang chờ gửi tới email của họ
        invitationService.inviteByOwner(tripId, owner, new InviteRequest(List.of(editor), null, "VIEWER"));
        ShareLinks links = shareService.getLinks(tripId, owner);
        shareService.join(links.editorToken(), editor);

        Long memberId = jdbc.queryForObject(
                "SELECT m.id FROM trip_members m JOIN users u ON u.id = m.user_id WHERE m.trip_id = ? AND u.email = ?",
                Long.class, tripId, editor);
        Integer before = jdbc.queryForObject("SELECT member_count FROM trips WHERE id = ?", Integer.class, tripId);
        assertThat(jdbc.queryForObject("SELECT status FROM trip_invitations WHERE trip_id = ? AND email = ?",
                String.class, tripId, editor)).isEqualTo("PENDING");

        shareService.removeMember(tripId, memberId, owner);

        assertThat(jdbc.queryForObject("SELECT status FROM trip_members WHERE id = ?", String.class, memberId))
                .isEqualTo("REMOVED");
        assertThat(jdbc.queryForObject("SELECT status FROM trip_invitations WHERE trip_id = ? AND email = ?",
                String.class, tripId, editor)).isEqualTo("REVOKED");
        Integer after = jdbc.queryForObject("SELECT member_count FROM trips WHERE id = ?", Integer.class, tripId);
        assertThat(after).isEqualTo(before - 1);
        verify(mailService, times(1)).sendTripInvitation(any());
    }
}
