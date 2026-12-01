package hcmute.edu.vn.backend.service;

/** Quy định mật khẩu dùng chung cho đăng ký, đặt lại và đổi mật khẩu (frontend kiểm tra giống hệt). */
public final class PasswordPolicy {

    public static final int MIN_LENGTH = 8;
    /** BCrypt chỉ dùng 72 byte đầu. */
    public static final int MAX_LENGTH = 72;

    private PasswordPolicy() {
    }

    /** Ném Exception với thông báo tiếng Việt nếu mật khẩu không hợp lệ. */
    public static void requireValid(String password) throws Exception {
        if (password == null || password.isBlank()) {
            throw new Exception("Vui lòng nhập mật khẩu!");
        }
        if (password.length() < MIN_LENGTH) {
            throw new Exception("Mật khẩu cần ít nhất " + MIN_LENGTH + " ký tự.");
        }
        if (password.length() > MAX_LENGTH) {
            throw new Exception("Mật khẩu dài tối đa " + MAX_LENGTH + " ký tự.");
        }
    }
}
