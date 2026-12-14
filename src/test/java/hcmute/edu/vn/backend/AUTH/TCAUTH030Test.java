package hcmute.edu.vn.backend.AUTH;

import hcmute.edu.vn.backend.e2e.E2ESupport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.openqa.selenium.By;
import org.openqa.selenium.support.ui.ExpectedConditions;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * AC-AUTH-10, UC_03: đăng xuất.
 * TC-AUTH-030: bấm “Đăng xuất” trong menu tài khoản ở trang chủ → token và thông tin người dùng bị xóa khỏi
 *              trình duyệt, chuyển về trang đăng nhập (/login), không còn menu tài khoản.
 * TC-AUTH-031: sau khi đăng xuất, bấm Back / mở lại trang cần đăng nhập (/profile) → bị chuyển về /login.
 */
@Tag("e2e")
class TCAUTH030Test extends E2ESupport {

    @Test
    @DisplayName("TC-AUTH-030: Đăng xuất → xóa token, về trang đăng nhập")
    void logoutClearsSession() {
        loginUi(USER_A);
        visible(By.cssSelector("button[aria-haspopup='menu'][title]"));

        logoutUi();

        assertThat(js("return localStorage.getItem('token')")).isNull();
        assertThat(js("return localStorage.getItem('user')")).isNull();
        wait.until(ExpectedConditions.urlContains("/login"));
        visible(By.cssSelector("input[type='password']"));
        assertThat(driver.findElements(By.cssSelector("button[aria-haspopup='menu'][title]"))).isEmpty();
    }

    @Test
    @DisplayName("TC-AUTH-031: Sau khi đăng xuất, Back hoặc mở /profile bị chuyển về trang đăng nhập")
    void protectedPageAfterLogoutRedirectsToLogin() {
        long tripId = createTrip(apiToken(USER_A), "Chuyến đi kiểm thử đăng xuất", "2027-06-01", "2027-06-02");
        loginUi(USER_A);
        openPage("/trips/" + tripId);                           // trang chỉ xem được khi đã đăng nhập
        waitForText("Chuyến đi kiểm thử đăng xuất");
        driver.get(BASE_URL + "/");                              // trang chi tiết dùng thanh bên, menu tài khoản ở trang chủ
        logoutUi();

        // Bấm Back nhiều lần: không lần nào được hiện lại nội dung chuyến đi (kể cả từ bộ nhớ đệm trang);
        // nếu quay về đúng trang chuyến đi thì trang phải chuyển sang /login
        for (int i = 0; i < 3; i++) {
            driver.navigate().back();
            wait.until(d -> "complete".equals(js("return document.readyState")));
            if (driver.getCurrentUrl().contains("/trips/")) {
                wait.until(ExpectedConditions.urlContains("/login"));
            }
            assertThat(bodyText()).doesNotContain("Chuyến đi kiểm thử đăng xuất");
            assertThat(js("return localStorage.getItem('token')")).isNull();
        }

        // Mở trực tiếp URL trang cần đăng nhập: hồ sơ của tôi và chi tiết chuyến đi
        driver.get(BASE_URL + "/profile");
        wait.until(ExpectedConditions.urlContains("/login"));
        driver.get(BASE_URL + "/trips/" + tripId);
        wait.until(ExpectedConditions.urlContains("/login"));
        assertThat(bodyText()).doesNotContain("Chuyến đi kiểm thử đăng xuất");
    }
}
