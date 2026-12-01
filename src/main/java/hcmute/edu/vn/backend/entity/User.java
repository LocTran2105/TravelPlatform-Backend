package hcmute.edu.vn.backend.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Entity
@Table(name = "users")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "username", nullable = false, unique = true, length = 10)
    private String username;

    @Column(name = "email", nullable = false, unique = true, length = 255)
    private String email;

    @Column(name = "phone_number", unique = true, length = 20)
    private String phoneNumber;

    @JsonIgnore
    @Column(name = "password_hash", nullable = false, length = 255)
    private String passwordHash;

    /** Lần đặt lại / đổi mật khẩu gần nhất: token phát hành trước mốc này bị từ chối. */
    @JsonIgnore
    @Column(name = "password_changed_at")
    private LocalDateTime passwordChangedAt;

    @Column(name = "full_name", nullable = false, length = 150)
    private String fullName;

    @Column(name = "avatar", length = 1000)
    private String avatar;

    @Column(name = "role", nullable = false, length = 50)
    private String role = "ROLE_TRAVELLER";

    @Column(name = "status", nullable = false, length = 20)
    private String status = "ACTIVE";

    /** Lý do admin khóa tài khoản (null khi đang hoạt động). Hiện cho người dùng khi đăng nhập. */
    @JsonIgnore
    @Column(name = "locked_reason", length = 500)
    private String lockedReason;

    @JsonIgnore
    @Column(name = "locked_at")
    private LocalDateTime lockedAt;

    /** Id admin đã khóa (không map quan hệ để tránh nạp thêm User khi đọc). */
    @JsonIgnore
    @Column(name = "locked_by")
    private Long lockedBy;

    @JsonIgnore
    @Column(name = "reset_password_token", length = 255)
    private String resetPasswordToken;

    @JsonIgnore
    @Column(name = "token_expiry_date")
    private LocalDateTime tokenExpiryDate;

    /** Đã xác minh email (mã OTP khi đăng ký; đăng nhập Google / đặt lại mật khẩu qua email cũng tính). */
    @Column(name = "email_verified", nullable = false)
    private boolean emailVerified = false;

    @Column(name = "created_at", insertable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", insertable = false, updatable = false)
    private LocalDateTime updatedAt;
}