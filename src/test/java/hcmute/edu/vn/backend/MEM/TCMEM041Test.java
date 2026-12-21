package hcmute.edu.vn.backend.MEM;

import hcmute.edu.vn.backend.e2e.E2ESupport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.openqa.selenium.By;
import org.openqa.selenium.support.ui.ExpectedConditions;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * TC-MEM-041 (AC-MEM-05, UC_34 + UC_35): chia sẻ chế độ “Chỉ xem”, người nhận không chỉnh sửa được.
 * Điều kiện trước (API): user_a có chuyến đi 2 ngày; user_c chưa tham gia.
 * Giao diện: user_a mở “Chia sẻ”, chọn tab “Chỉ xem”, lấy liên kết; user_c mở liên kết, “Tham gia chuyến đi”.
 * Mong đợi: user_c xem được lịch trình (có nhãn “Chỉ xem”) nhưng không có nút “Sửa” / “Thêm địa điểm…”;
 * gọi API chỉnh sửa bằng token của user_c bị 403.
 */
@Tag("e2e")
class TCMEM041Test extends E2ESupport {

    @Test
    @DisplayName("TC-MEM-041: Chia sẻ “Chỉ xem” → người nhận xem được nhưng không sửa được (giao diện + API 403)")
    void viewOnlyShareCannotEdit() {
        String title = "Chia sẻ chỉ xem E2E " + System.currentTimeMillis();
        long tripId = createTrip(apiToken(USER_A), title, "2027-09-01", "2027-09-02");

        // user_a lấy liên kết “Chỉ xem”
        loginUi(USER_A);
        openPage("/trips/" + tripId);
        waitForText(title);
        clickable(button("Mời & chia sẻ")).click();
        // Hộp thoại có hai nhóm quyền (mời qua email, gửi link); link mặc định là “Chỉ xem”
        By viewerTab = By.xpath("//*[@role='tablist' and @aria-label='Quyền của người có link']//*[@role='tab' and normalize-space()='Chỉ xem']");
        clickable(viewerTab).click();
        wait.until(ExpectedConditions.attributeToBe(viewerTab, "aria-selected", "true"));
        By linkInput = By.cssSelector("input[aria-label='Link chia sẻ']");
        wait.until(d -> d.findElement(linkInput).getAttribute("value").contains("/share/"));
        waitForText("chỉ xem được chuyến đi, không chỉnh sửa");
        String viewerLink = driver.findElement(linkInput).getAttribute("value");
        assertThat(viewerLink).startsWith(BASE_URL + "/share/");

        // user_c mở liên kết và tham gia
        js("localStorage.clear()");
        loginUi(USER_C);
        driver.get(viewerLink);
        waitForText("Quyền: chỉ xem");
        clickable(button("Tham gia chuyến đi")).click();
        wait.until(ExpectedConditions.urlMatches(".*/trips/" + tripId + "([/?#].*)?$"));
        waitForText(title);

        // Giao diện: xem được lịch trình nhưng không có thao tác sửa
        wait.until(ExpectedConditions.numberOfElementsToBe(By.cssSelector("[data-day-id]"), 2));
        visible(By.xpath("//span[normalize-space()='Chỉ xem']"));
        assertThat(driver.findElements(button("Sửa"))).isEmpty();
        assertThat(driver.findElements(buttonContaining("Thêm địa điểm vào Ngày"))).isEmpty();
        assertThat(driver.findElements(button("Mời & chia sẻ"))).isEmpty();

        // API: user_c thử thêm ngày → 403
        ApiResponse edit = api("POST", "/api/trips/" + tripId + "/days?dayNumber=3", apiToken(USER_C), null);
        assertThat(edit.status()).isEqualTo(403);
        assertThat(edit.body()).contains("Bạn chỉ có quyền xem chuyến đi này");
    }
}
