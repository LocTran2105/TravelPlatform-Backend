package hcmute.edu.vn.backend.AUTH;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.firefox.FirefoxDriver;
import org.openqa.selenium.firefox.FirefoxOptions;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.WebDriverWait;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

@Tag("e2e")
class TCAUTH002Test {

    private static final String BASE_URL = System.getProperty("e2e.baseUrl", "http://localhost:5173");

    private WebDriver driver;
    private WebDriverWait wait;

    @BeforeEach
    void setUp() {
        FirefoxOptions options = new FirefoxOptions();
        if (Boolean.getBoolean("e2e.headless")) {
            options.addArguments("-headless");
        }
        driver = new FirefoxDriver(options);
        driver.manage().window().maximize();
        wait = new WebDriverWait(driver, Duration.ofSeconds(10));
    }

    @AfterEach
    void tearDown() {
        if (driver != null) {
            driver.quit();
        }
    }

    @Test
    @DisplayName("TC-AUTH-002: Đăng ký qua giao diện chuyển sang màn hình nhập mã xác minh")
    void registerViaUi_showsVerificationScreen() {
        long ts = System.currentTimeMillis();
        String email = "e2e" + ts + "@test.com";               // mỗi lần chạy một email mới
        String phone = "09" + String.valueOf(ts).substring(5); // 10 số, không trùng

        // Mở trang chủ, vào trang đăng ký
        driver.get(BASE_URL + "/");
        // Giao diện theo ngôn ngữ trình duyệt: tìm liên kết theo cả tiếng Việt và tiếng Anh
        wait.until(ExpectedConditions.elementToBeClickable(
                By.xpath("//a[normalize-space()='Đăng ký' or normalize-space()='Sign up']"))).click();

        // Điền form
        wait.until(ExpectedConditions.visibilityOfElementLocated(By.name("fullName"))).sendKeys("Nguyen Van A");
        driver.findElement(By.name("phoneNumber")).sendKeys(phone);
        driver.findElement(By.name("email")).sendKeys(email);
        driver.findElement(By.name("password")).sendKeys("12345678");
        driver.findElement(By.name("confirmPassword")).sendKeys("12345678");

        // Bấm nút Đăng ký (nút submit của form)
        driver.findElement(By.cssSelector("form button[type='submit']")).click();

        // KIỂM TRA KẾT QUẢ: trong 10 giây chuyển sang trang nhập mã, URL mang đúng email vừa đăng ký
        // (đồng thời là hồi quy BUG-1: nếu đăng ký lại chậm 22 giây thì test fail)
        wait.until(ExpectedConditions.urlContains("/verify-email"));
        String url = URLDecoder.decode(driver.getCurrentUrl(), StandardCharsets.UTF_8);
        Assertions.assertTrue(url.contains("email=" + email),
                "Trang xác minh phải nhận đúng email vừa đăng ký, URL thực tế: " + url);
    }
}