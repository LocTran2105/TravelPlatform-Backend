package hcmute.edu.vn.backend.NFR;

import hcmute.edu.vn.backend.e2e.E2ESupport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.openqa.selenium.By;
import org.openqa.selenium.NoAlertPresentException;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * TC-NFR-005 (AC-NFR-04): chống XSS qua tên chuyến đi.
 * Điều kiện trước (API): user_a tạo chuyến đi tên {@code <img src=x onerror=alert(1)>}.
 * Mong đợi: mở trang chi tiết và trang chủ không bật hộp thoại alert, không sinh thẻ img từ tên;
 * tên hiển thị nguyên dạng chữ.
 */
@Tag("e2e")
class TCNFR005Test extends E2ESupport {

    private static final String PAYLOAD = "<img src=x onerror=alert(1)>";

    @Test
    @DisplayName("TC-NFR-005: Tên chuyến đi chứa mã HTML/JS được hiển thị dạng chữ, không chạy script")
    void xssInTripTitleIsEscaped() throws InterruptedException {
        long tripId = createTrip(apiToken(USER_A), PAYLOAD, "2027-10-01", "2027-10-02");

        loginUi(USER_A);
        // Nếu payload được chèn thành HTML, thẻ img lỗi sẽ chạy onerror → hộp thoại alert thật của trình duyệt
        openPage("/trips/" + tripId);
        waitForText(PAYLOAD);
        Thread.sleep(Duration.ofSeconds(1).toMillis());   // cho onerror (nếu có) kịp chạy

        assertThatThrownBy(() -> driver.switchTo().alert()).isInstanceOf(NoAlertPresentException.class);
        assertThat(driver.findElements(By.cssSelector("img[src='x']"))).isEmpty();
        // Tiêu đề chuyến đi (một trong các thẻ h1) hiển thị nguyên dạng chữ
        assertThat(driver.findElements(By.tagName("h1"))).extracting(e -> e.getText().trim()).contains(PAYLOAD);

        driver.get(BASE_URL + "/");
        waitForText(PAYLOAD);
        Thread.sleep(Duration.ofSeconds(1).toMillis());
        assertThatThrownBy(() -> driver.switchTo().alert()).isInstanceOf(NoAlertPresentException.class);
        assertThat(driver.findElements(By.cssSelector("img[src='x']"))).isEmpty();
    }
}
