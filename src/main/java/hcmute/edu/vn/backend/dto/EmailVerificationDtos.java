package hcmute.edu.vn.backend.dto;

/** Request/response cho luồng xác nhận bằng mã OTP gửi qua email (đăng ký, đổi mật khẩu). */
public final class EmailVerificationDtos {

    private EmailVerificationDtos() {}

    /**
     * Đã tạo mã và đang gửi email: email nhận, mã còn hiệu lực bao lâu, bao lâu nữa mới được gửi lại.
     * verificationRequired = false: tài khoản demo, không gửi mã, đăng nhập được ngay.
     * deliveryId: dùng hỏi GET /api/auth/code-delivery/{id} xem email đã gửi đi được chưa.
     */
    public record CodeSentResponse(String message, String email, int expiresInMinutes, int resendAfterSeconds,
                                   boolean verificationRequired, String deliveryId) {

        public CodeSentResponse(String message, String email, int expiresInMinutes, int resendAfterSeconds,
                                String deliveryId) {
            this(message, email, expiresInMinutes, resendAfterSeconds, true, deliveryId);
        }

        public static CodeSentResponse noVerificationNeeded(String email) {
            return new CodeSentResponse("Tài khoản demo đã được tạo, bạn có thể đăng nhập ngay.", email, 0, 0, false, null);
        }
    }

    /** GET /api/auth/code-delivery/{id}: SENDING | SENT | FAILED | UNKNOWN (id lạ hoặc đã quá cũ). */
    public record CodeDeliveryResponse(String status, String message) {}

    /** POST /api/auth/verify-email */
    public record VerifyEmailRequest(String email, String code) {}

    /** POST /api/auth/resend-verification */
    public record EmailRequest(String email) {}

    /** POST /api/users/change-password/request */
    public record ChangePasswordRequest(String oldPassword, String newPassword) {}

    /** POST /api/users/change-password/confirm */
    public record CodeRequest(String code) {}
}
