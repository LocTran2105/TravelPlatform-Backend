package hcmute.edu.vn.backend.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** AC-AUTH-03: mật khẩu từ 8 đến 72 ký tự (TC-AUTH-007 → 009 và các ca biên bổ sung). */
class PasswordPolicyTest {

    @Test
    @DisplayName("TC-AUTH-007: Mật khẩu hợp lệ được chấp nhận")
    void validPassword_isAccepted() {
        assertThatCode(() -> PasswordPolicy.requireValid("Passw0rd!2026"))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("TC-AUTH-008: Mật khẩu 7 ký tự (ngay dưới biên dưới) bị từ chối")
    void sevenChars_isRejected() {
        assertThatThrownBy(() -> PasswordPolicy.requireValid("Abc123!"))
                .isInstanceOf(Exception.class);
    }

    @Test
    @DisplayName("TC-AUTH-009: Mật khẩu đúng 8 ký tự (tại biên dưới) được chấp nhận")
    void eightChars_isAccepted() {
        assertThatCode(() -> PasswordPolicy.requireValid("Abc123!x"))
                .doesNotThrowAnyException();
    }

    // ---------- Ca biên bổ sung ----------

    @Test
    @DisplayName("Bổ sung: Mật khẩu đúng 72 ký tự (tại biên trên) được chấp nhận")
    void seventyTwoChars_isAccepted() {
        assertThatCode(() -> PasswordPolicy.requireValid("a".repeat(72)))
                .doesNotThrowAnyException();
    }

    @ParameterizedTest(name = "Bổ sung: \"{0}\" bị từ chối")
    @NullSource
    @ValueSource(strings = {"", "   "})
    void nullOrBlank_isRejected(String password) {
        assertThatThrownBy(() -> PasswordPolicy.requireValid(password))
                .isInstanceOf(Exception.class);
    }

    @Test
    @DisplayName("Bổ sung: Mật khẩu 73 ký tự (vượt biên trên) bị từ chối")
    void seventyThreeChars_isRejected() {
        assertThatThrownBy(() -> PasswordPolicy.requireValid("a".repeat(73)))
                .isInstanceOf(Exception.class);
    }
}