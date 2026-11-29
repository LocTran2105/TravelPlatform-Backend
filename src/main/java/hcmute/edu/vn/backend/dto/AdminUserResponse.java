package hcmute.edu.vn.backend.dto;

import hcmute.edu.vn.backend.entity.User;

import java.time.LocalDateTime;

/** Một dòng trong danh sách người dùng của Admin. */
public record AdminUserResponse(
        Long id,
        String username,
        String email,
        String phoneNumber,
        String fullName,
        String avatar,
        String role,
        String status,
        boolean emailVerified,
        /** Tài khoản demo (email thuộc DEMO_EMAIL_DOMAINS, vd. partner seed @example.com). */
        boolean demo,
        String lockedReason,
        LocalDateTime lockedAt,
        LocalDateTime createdAt
) {

    public static AdminUserResponse from(User user, boolean demo) {
        return new AdminUserResponse(
                user.getId(),
                user.getUsername(),
                user.getEmail(),
                user.getPhoneNumber(),
                user.getFullName(),
                user.getAvatar(),
                user.getRole(),
                user.getStatus(),
                user.isEmailVerified(),
                demo,
                user.getLockedReason(),
                user.getLockedAt(),
                user.getCreatedAt()
        );
    }
}
