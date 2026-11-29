package hcmute.edu.vn.backend.dto;

/** Request/response cho luồng xác nhận bằng mã OTP gửi qua email (đăng ký, đổi mật khẩu). */
public final class EmailVerificationDtos {

    private EmailVerificationDtos() {}

    /**
     * Đã gửi mã: email nhận, mã còn hiệu lực bao lâu, bao lâu nữa mới được gửi lại.
     * verificationRequired = false: tài khoản demo, không gửi mã, đăng nhập được ngay.
     */
    public record CodeSentResponse(String message, String email, int expiresInMinutes, int resendAfterSeconds,
                                   boolean verificationRequired) {

        public CodeSentResponse(String message, String email, int expiresInMinutes, int resendAfterSeconds) {
            this(message, email, expiresInMinutes, resendAfterSeconds, true);
        }

        public static CodeSentResponse noVerificationNeeded(String email) {
            return new CodeSentResponse("Tài khoản demo đã được tạo, bạn có thể đăng nhập ngay.", email, 0, 0, false);
        }
    }

    /** POST /api/auth/verify-email */
    public record VerifyEmailRequest(String email, String code) {}

    /** POST /api/auth/resend-verification */
    public record EmailRequest(String email) {}

    /** POST /api/users/change-password/request */
    public record ChangePasswordRequest(String oldPassword, String newPassword) {}

    /** POST /api/users/change-password/confirm */
    public record CodeRequest(String code) {}
}
