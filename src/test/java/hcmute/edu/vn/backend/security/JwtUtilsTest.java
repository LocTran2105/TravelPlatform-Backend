package hcmute.edu.vn.backend.security;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Mô-đun AUTH – JwtUtils (AC-AUTH-09): token ký đúng khóa mới hợp lệ (TC-AUTH-026/028/029 ở tầng đơn vị).
 */
class JwtUtilsTest {

    private static final String SECRET = "0123456789abcdef0123456789abcdef-test-secret";

    @Test
    @DisplayName("TC-AUTH-026 (đơn vị): Token vừa tạo hợp lệ và đọc lại đúng email, thời điểm phát hành")
    void roundTrip() {
        JwtUtils jwt = new JwtUtils(SECRET, 60_000, false);
        String token = jwt.generateJwtTokenFromEmail("a@test.com");
        assertThat(jwt.validateJwtToken(token)).isTrue();
        assertThat(jwt.getEmailFromToken(token)).isEqualTo("a@test.com");
        assertThat(jwt.getIssuedAtFromToken(token)).isBeforeOrEqualTo(new Date());
    }

    @Test
    @DisplayName("TC-AUTH-028 (đơn vị): Token bị sửa chữ ký, ký bằng khóa khác, chuỗi rác → không hợp lệ")
    void tampered() {
        JwtUtils jwt = new JwtUtils(SECRET, 60_000, false);
        String token = jwt.generateJwtTokenFromEmail("a@test.com");
        char last = token.charAt(token.length() - 2);
        String tampered = token.substring(0, token.length() - 2) + (last == 'A' ? 'B' : 'A') + token.charAt(token.length() - 1);
        assertThat(jwt.validateJwtToken(tampered)).isFalse();
        String other = new JwtUtils("another-secret-another-secret-another-secret", 60_000, false).generateJwtTokenFromEmail("a@test.com");
        assertThat(jwt.validateJwtToken(other)).isFalse();
        assertThat(jwt.validateJwtToken("khong-phai-token")).isFalse();
        assertThat(jwt.validateJwtToken("")).isFalse();
    }

    @Test
    @DisplayName("TC-AUTH-029 (đơn vị): Token đã hết hạn → không hợp lệ")
    void expired() {
        JwtUtils jwt = new JwtUtils(SECRET, -1_000, false);
        assertThat(jwt.validateJwtToken(jwt.generateJwtTokenFromEmail("a@test.com"))).isFalse();
    }

    @Test
    @DisplayName("Khóa ký: thiếu thì sinh khóa tạm; ngắn hơn 32 ký tự thì từ chối khởi động")
    void secretRules() {
        JwtUtils random = new JwtUtils("", 60_000, false);
        assertThat(random.validateJwtToken(random.generateJwtTokenFromEmail("a@test.com"))).isTrue();
        assertThatThrownBy(() -> new JwtUtils("short-secret", 60_000, false))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("quá ngắn");
    }
}
