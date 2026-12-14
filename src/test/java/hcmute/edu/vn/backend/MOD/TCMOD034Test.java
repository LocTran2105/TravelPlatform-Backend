package hcmute.edu.vn.backend.MOD;

import hcmute.edu.vn.backend.e2e.E2ESupport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.openqa.selenium.By;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.ui.ExpectedConditions;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * TC-MOD-034 (AC-MOD-04, UC_48 + UC_65): báo cáo bài viết → kiểm duyệt viên ẩn → người dùng không còn thấy bài.
 * Điều kiện trước (API): user_a có bài viết công khai.
 * Giao diện: user_b báo cáo bài trên bảng tin (menu “Tùy chọn bài viết” → “Báo cáo bài viết” → Spam);
 * mod_1 mở hàng đợi kiểm duyệt, mở nội dung, “Ẩn nội dung” kèm lý do; user_b tải lại bảng tin.
 * Mong đợi: bài không còn trên bảng tin của user_b; mở URL bài báo không tìm thấy.
 */
@Tag("e2e")
class TCMOD034Test extends E2ESupport {

    @Test
    @DisplayName("TC-MOD-034: Báo cáo – ẩn – người dùng không còn thấy bài (giao diện)")
    void reportHideAndPostDisappears() {
        String caption = "Bài quảng cáo E2E " + System.currentTimeMillis() + " – liên hệ ngay để được giảm giá";
        ApiResponse created = apiMultipart("/api/posts", apiToken(USER_A), "caption", caption, "visibility", "PUBLIC");
        assertThat(created.status()).as(created.body()).isEqualTo(200);
        long postId = jsonLong(created.body(), "id");
        By card = By.xpath("//article[contains(normalize-space(), " + quote(caption) + ")]");

        // 1. user_b báo cáo bài trên bảng tin
        loginUi(USER_B);
        openPage("/community");
        WebElement post = visible(card);
        post.findElement(By.cssSelector("button[aria-label='Tùy chọn bài viết']")).click();
        clickable(By.xpath("//button[contains(normalize-space(), 'Báo cáo bài viết')]")).click();
        WebElement dialog = visible(By.cssSelector("[aria-labelledby='report-dialog-title']"));
        dialog.findElement(By.cssSelector("input[name='report-reason'][value='SPAM']")).click();
        dialog.findElement(By.xpath(".//button[@type='submit']")).click();
        waitForText("Cảm ơn bạn. Chúng tôi sẽ xem xét báo cáo sớm.");

        // 2. mod_1 ẩn bài từ hàng đợi kiểm duyệt
        js("localStorage.clear()");
        loginUi(MOD_1);
        wait.until(ExpectedConditions.urlContains("/moderation"));
        openPage("/moderation/queue");
        clickable(By.xpath("//a[contains(@href, '/moderation/content/') and contains(normalize-space(), "
                + quote(caption.substring(0, 30)) + ")]")).click();
        wait.until(ExpectedConditions.urlContains("/" + postId));
        clickable(button("Ẩn nội dung")).click();
        WebElement action = visible(By.cssSelector("[role='dialog'][aria-labelledby='mod-action-title']"));
        action.findElement(By.tagName("textarea")).sendKeys("Spam quảng cáo");
        action.findElement(By.xpath(".//button[normalize-space()='Ẩn nội dung']")).click();
        waitForText("Nội dung đang bị ẩn");

        // 3. user_b không còn thấy bài
        js("localStorage.clear()");
        loginUi(USER_B);
        openPage("/community");
        // Bảng tin đã tải xong: có bài khác, hoặc trống (“Chưa có bài viết nào”) khi bài duy nhất đã bị ẩn
        wait.until(d -> !d.findElements(By.cssSelector("article")).isEmpty()
                || d.findElement(By.tagName("body")).getText().contains("Chưa có bài viết nào"));
        assertThat(driver.findElements(card)).isEmpty();
        driver.get(BASE_URL + "/posts/" + postId);
        waitForText("Bài viết không tồn tại, đã bị xóa hoặc bạn không có quyền xem.");
        assertThat(bodyText()).doesNotContain(caption);
    }

    private static String quote(String s) {
        return "'" + s.replace("'", "") + "'";
    }
}
