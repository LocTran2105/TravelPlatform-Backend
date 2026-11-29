package hcmute.edu.vn.backend.dto;

/** Khóa / mở khóa tài khoản. reason bắt buộc khi khóa (hiện cho người dùng khi đăng nhập). */
public record AdminUserStatusRequest(
        String status,
        String reason
) {
}
