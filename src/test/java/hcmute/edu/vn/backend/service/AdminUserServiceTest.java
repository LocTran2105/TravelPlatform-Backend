package hcmute.edu.vn.backend.service;

import hcmute.edu.vn.backend.dto.AdminUserResponse;
import hcmute.edu.vn.backend.dto.AdminUserStatusRequest;
import hcmute.edu.vn.backend.entity.User;
import hcmute.edu.vn.backend.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class AdminUserServiceTest {

    private UserRepository users;
    private PartnerAuditService audit;
    private MailService mail;
    private AdminUserService service;
    private User admin;
    private User target;

    @BeforeEach
    void setUp() {
        users = mock(UserRepository.class);
        audit = mock(PartnerAuditService.class);
        mail = mock(MailService.class);
        service = new AdminUserService(users, audit, new DemoAccountPolicy("example.com"), mail, mock(JdbcTemplate.class));

        admin = user(1L, "admin@gmail.com", "ROLE_ADMIN");
        target = user(2L, "ban@gmail.com", "ROLE_TRAVELLER");
        when(users.findByEmail("admin@gmail.com")).thenReturn(Optional.of(admin));
        when(users.findById(1L)).thenReturn(Optional.of(admin));
        when(users.findById(2L)).thenReturn(Optional.of(target));
        when(users.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private static User user(Long id, String email, String role) {
        User u = new User();
        u.setId(id);
        u.setEmail(email);
        u.setFullName("Người " + id);
        u.setRole(role);
        u.setStatus("ACTIVE");
        return u;
    }

    @Test
    @DisplayName("TC-ADMIN-001: Khóa tài khoản phải có lý do (ít nhất 5 ký tự)")
    void khoaPhaiCoLyDo() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> service.updateStatus(2L, new AdminUserStatusRequest("LOCKED", " ab "), "admin@gmail.com"));
        assertTrue(e.getMessage().contains("lý do"));
        assertEquals("ACTIVE", target.getStatus());
        verifyNoInteractions(mail);
    }

    @Test
    @DisplayName("TC-ADMIN-002 (đơn vị): Admin khóa tài khoản → LOCKED, lưu lý do và người khóa, ghi audit, gửi email thông báo")
    void khoaGhiLyDoNguoiKhoaVaGuiEmail() {
        AdminUserResponse res = service.updateStatus(2L,
                new AdminUserStatusRequest("locked", "Spam quảng cáo nhiều lần"), "admin@gmail.com");

        assertEquals("LOCKED", res.status());
        assertEquals("Spam quảng cáo nhiều lần", target.getLockedReason());
        assertEquals(1L, target.getLockedBy());
        assertNotNull(target.getLockedAt());
        verify(mail).sendAccountStatusNotice("ban@gmail.com", "Người 2", true, "Spam quảng cáo nhiều lần");
        verify(audit).log(eq("admin@gmail.com"), isNull(), eq(AdminUserService.ACTION_STATUS), eq("USER"), eq(2L), any(), any());
    }

    @Test
    @DisplayName("TC-ADMIN-003: Mở khóa tài khoản → ACTIVE, xóa lý do khóa")
    void moKhoaXoaLyDo() {
        target.setStatus("LOCKED");
        target.setLockedReason("abcdef");
        target.setLockedBy(1L);

        AdminUserResponse res = service.updateStatus(2L, new AdminUserStatusRequest("ACTIVE", null), "admin@gmail.com");

        assertEquals("ACTIVE", res.status());
        assertNull(target.getLockedReason());
        assertNull(target.getLockedBy());
        assertNull(target.getLockedAt());
        verify(mail).sendAccountStatusNotice("ban@gmail.com", "Người 2", false, null);
    }

    @Test
    @DisplayName("TC-ADMIN-004: Không khóa được tài khoản Admin khác và không tự khóa chính mình")
    void khongKhoaDuocAdminVaChinhMinh() {
        assertThrows(IllegalStateException.class,
                () -> service.updateStatus(1L, new AdminUserStatusRequest("LOCKED", "lý do đủ dài"), "admin@gmail.com"));
        User otherAdmin = user(3L, "admin2@gmail.com", "ROLE_ADMIN");
        when(users.findById(3L)).thenReturn(Optional.of(otherAdmin));
        assertThrows(IllegalStateException.class,
                () -> service.updateStatus(3L, new AdminUserStatusRequest("LOCKED", "lý do đủ dài"), "admin@gmail.com"));
        assertEquals("ACTIVE", otherAdmin.getStatus());
    }

    @Test
    @DisplayName("TC-ADMIN-005: Khóa tài khoản demo → không gửi email ra ngoài")
    void taiKhoanDemoKhongGuiEmail() {
        User demo = user(4L, "dlcf01@example.com", "ROLE_PARTNER");
        when(users.findById(4L)).thenReturn(Optional.of(demo));

        AdminUserResponse res = service.updateStatus(4L, new AdminUserStatusRequest("LOCKED", "Thử khóa demo"), "admin@gmail.com");

        assertTrue(res.demo());
        assertEquals("LOCKED", demo.getStatus());
        verify(mail, never()).sendAccountStatusNotice(anyString(), anyString(), anyBoolean(), any());
    }

    @Test
    @DisplayName("TC-ADMIN-006: Admin xác minh email thủ công cho người dùng, ghi audit")
    void xacMinhEmailThuCong() {
        target.setEmailVerified(false);
        AdminUserResponse res = service.verifyEmail(2L, "admin@gmail.com");
        assertTrue(res.emailVerified());
        verify(audit).log(eq("admin@gmail.com"), isNull(), eq(AdminUserService.ACTION_VERIFY_EMAIL), eq("USER"), eq(2L), any(), any());
    }
}
