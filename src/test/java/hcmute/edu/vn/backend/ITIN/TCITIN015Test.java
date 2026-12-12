package hcmute.edu.vn.backend.ITIN;

import hcmute.edu.vn.backend.e2e.E2ESupport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.openqa.selenium.By;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.ui.ExpectedConditions;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * TC-ITIN-015 (AC-ITIN-03, UC_12 + UC_19 + UC_20): luồng tạo chuyến đi → thêm ngày → thêm điểm đến.
 * Điều kiện trước (API): user_a có chuyến đi 2 ngày 01–02/07/2027.
 * Giao diện: “Sửa” thông tin chuyến đi, kéo dài ngày kết thúc thêm 1 ngày → lịch trình có 3 ngày;
 * ở Ngày 1 bấm “Thêm địa điểm vào Ngày 1” → “Ghim vị trí”, nhập tọa độ + tên → lưu.
 * Mong đợi: sau khi tải lại trang vẫn có 3 ngày và điểm đến nằm trong Ngày 1; API xác nhận cùng dữ liệu.
 */
@Tag("e2e")
class TCITIN015Test extends E2ESupport {

    private static final By DAYS = By.cssSelector("[data-day-id]");

    @Test
    @DisplayName("TC-ITIN-015: Thêm ngày và điểm đến qua giao diện, dữ liệu còn sau khi tải lại")
    void addDayAndDestinationViaUi() {
        String token = apiToken(USER_A);
        String title = "Đà Lạt E2E " + System.currentTimeMillis();
        long tripId = createTrip(token, title, "2027-07-01", "2027-07-02");
        String placeName = "Quán cà phê E2E " + System.currentTimeMillis() % 100000;

        loginUi(USER_A);
        openPage("/trips/" + tripId);
        waitForText(title);
        wait.until(ExpectedConditions.numberOfElementsToBe(DAYS, 2));

        // 1. Kéo dài chuyến đi thêm 1 ngày
        clickable(button("Sửa")).click();
        WebElement end = visible(By.id("edit-trip-end"));
        setReactValue(end, "2027-07-03");
        waitForText("Chuyến đi thành 3 ngày");
        clickable(By.cssSelector("[aria-labelledby='edit-trip-title'] form button[type='submit']")).click();
        waitForText("Đã cập nhật thông tin chuyến đi.");
        wait.until(ExpectedConditions.numberOfElementsToBe(DAYS, 3));

        // 2. Ghim một điểm đến vào Ngày 1
        WebElement day1 = driver.findElements(DAYS).get(0);
        day1.findElement(By.xpath(".//button[contains(normalize-space(), 'Thêm địa điểm vào Ngày 1')]")).click();
        clickable(buttonContaining("Ghim vị trí")).click();
        WebElement dialog = visible(By.cssSelector("[role='dialog'][aria-labelledby='pin-place-title']"));
        dialog.findElement(By.cssSelector("input[aria-label='Tọa độ, link Google Maps hoặc địa chỉ']"))
                .sendKeys("11.9404, 108.4583");
        dialog.findElement(By.xpath(".//button[normalize-space()='Đến']")).click();
        dialog.findElement(By.cssSelector("input[placeholder^='VD: Quán bún bò']")).sendKeys(placeName);
        dialog.findElement(By.xpath(".//button[@type='submit']")).click();
        waitForText("Đã ghim \"" + placeName + "\" vào Ngày 1.");

        // 3. Tải lại trang: dữ liệu đã được lưu phía máy chủ
        driver.navigate().refresh();
        waitForText(title);
        wait.until(ExpectedConditions.numberOfElementsToBe(DAYS, 3));
        List<WebElement> days = driver.findElements(DAYS);
        wait.until(d -> days.get(0).getText().contains(placeName));
        assertThat(days.get(1).getText()).doesNotContain(placeName);
        assertThat(days.get(2).getText()).doesNotContain(placeName);

        ApiResponse detail = api("GET", "/api/trips/" + tripId, token, null);
        assertThat(detail.status()).isEqualTo(200);
        assertThat(detail.body()).contains("\"endDate\":\"2027-07-03\"").contains(placeName);
    }
}
