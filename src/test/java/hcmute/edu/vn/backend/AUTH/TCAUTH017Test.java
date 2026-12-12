package hcmute.edu.vn.backend.AUTH;

import hcmute.edu.vn.backend.e2e.E2ESupport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.openqa.selenium.By;
import org.openqa.selenium.WebElement;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * TC-AUTH-017 (AC-AUTH-05, UC_03): đăng nhập qua giao diện bằng tài khoản cố định user_a.
 * Mong đợi: rời trang /login về trang chủ, menu tài khoản hiển thị đúng tên người dùng, token JWT được lưu.
 * Chạy: bash api-tests/run-e2e-tests.sh
 */
@Tag("e2e")
class TCAUTH017Test extends E2ESupport {

    @Test
    @DisplayName("TC-AUTH-017: Đăng nhập qua giao diện → về trang chủ, hiển thị tên người dùng")
    void loginShowsUserName() {
        loginUi(USER_A);

        assertThat(driver.getCurrentUrl()).doesNotContain("/login");
        WebElement account = visible(By.cssSelector("button[aria-haspopup='menu'][title]"));
        assertThat(account.getAttribute("title")).isEqualTo("Người dùng A");
        assertThat((String) js("return localStorage.getItem('token')")).startsWith("eyJ");
        assertThat((String) js("return localStorage.getItem('user')")).contains("user.a@example.com");
    }
}
