package hcmute.edu.vn.backend.service;

/** Đăng nhập bằng tài khoản chưa xác minh email. Controller trả 403 kèm code EMAIL_NOT_VERIFIED. */
public class EmailNotVerifiedException extends Exception {

    public static final String CODE = "EMAIL_NOT_VERIFIED";

    private final String email;

    public EmailNotVerifiedException(String email) {
        super("Email của bạn chưa được xác minh. Vui lòng nhập mã xác nhận đã gửi tới email để kích hoạt tài khoản.");
        this.email = email;
    }

    public String getEmail() {
        return email;
    }
}
