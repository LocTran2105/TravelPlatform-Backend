package hcmute.edu.vn.backend.MEM;

import hcmute.edu.vn.backend.e2e.E2ESupport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.openqa.selenium.By;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.WebDriverWait;

import java.time.Duration;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * TC-MEM-026 (AC-MEM-03, UC_32 + UC_33): mời bạn đồng hành qua email và chấp nhận lời mời.
 * Điều kiện trước (API): user_a có chuyến đi; user_b chưa là thành viên.
 * Giao diện: user_a mở “Mời & chia sẻ”, nhập email user_b, gửi lời mời → email mời tới hộp thư giả lập;
 * user_b đăng nhập, mở liên kết trong email, bấm “Tham gia chuyến đi”.
 * Mong đợi: user_b thấy chuyến đi trong “Chuyến đi của tôi” (trang chủ) và mở được trang chi tiết.
 */
@Tag("e2e")
class TCMEM026Test extends E2ESupport {

    private static final Pattern INVITE_LINK = Pattern.compile("(https?://[^\s\"<>]+/invite/[A-Za-z0-9_-]+)");

    @Test
    @DisplayName("TC-MEM-026: Mời qua email trong hộp thoại Chia sẻ và chấp nhận lời mời trên giao diện")
    void inviteByEmailAndAccept() {
        String title = "Nhóm E2E mời " + System.currentTimeMillis();
        long tripId = createTrip(apiToken(USER_A), title, "2027-08-01", "2027-08-02");
        int mailsBefore = countInviteLinks(mailbox(USER_B));

        // user_a gửi lời mời trong hộp thoại Chia sẻ
        loginUi(USER_A);
        openPage("/trips/" + tripId);
        waitForText(title);
        clickable(button("Mời & chia sẻ")).click();
        WebElement invite = visible(By.cssSelector("input[aria-label='Mời bằng email hoặc tên người dùng']"));
        invite.sendKeys(USER_B);
        clickable(buttonContaining("Gửi lời mời")).click();
        waitForText("Đã gửi 1 lời mời.");

        // Email mời tới hộp thư của user_b (gửi ở luồng nền)
        String link = new WebDriverWait(driver, Duration.ofSeconds(20)).until(d -> {
            String mails = mailbox(USER_B);
            return countInviteLinks(mails) > mailsBefore ? lastInviteLink(mails) : null;
        });
        assertThat(link).startsWith(BASE_URL + "/invite/");

        // user_b đăng nhập và chấp nhận
        js("localStorage.clear()");
        loginUi(USER_B);
        driver.get(link);
        waitForText(title);
        clickable(button("Tham gia chuyến đi")).click();
        wait.until(ExpectedConditions.urlMatches(".*/trips/" + tripId + "([/?#].*)?$"));
        waitForText(title);

        // “Chuyến đi của tôi” trên trang chủ có chuyến đi này
        driver.get(BASE_URL + "/");
        waitForText(title);
        clickable(By.cssSelector("[role='link'][aria-label='Mở chuyến đi " + title + "']")).click();
        wait.until(ExpectedConditions.urlContains("/trips/" + tripId));
        waitForText(title);
        assertThat(bodyText()).doesNotContain("Bạn không phải thành viên");
    }

    private static int countInviteLinks(String mails) {
        Matcher m = INVITE_LINK.matcher(mails);
        int n = 0;
        while (m.find()) n++;
        return n;
    }

    private static String lastInviteLink(String mails) {
        Matcher m = INVITE_LINK.matcher(mails);
        String last = null;
        while (m.find()) last = m.group(1);
        return last;
    }
}
