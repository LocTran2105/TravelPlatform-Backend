package hcmute.edu.vn.backend.TRIP;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.openqa.selenium.By;
import org.openqa.selenium.JavascriptExecutor;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.firefox.FirefoxDriver;
import org.openqa.selenium.firefox.FirefoxOptions;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.Select;
import org.openqa.selenium.support.ui.WebDriverWait;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * TC-TRIP-002 (AC-TRIP-01, UC_12): tạo chuyến đi qua giao diện.
 * Mong đợi: tạo thành công, chuyển tới trang chi tiết /trips/{id} của đúng chuyến vừa tạo, hiển thị đúng điểm đến.
 * (Việc chuyến đi có trong danh sách “Chuyến đi của tôi” được kiểm thử ở tầng API: TC-TRIP-019.)
 *
 * Test chạy trên backend thật (CSDL thật), nên @AfterEach xóa chuyến đi vừa tạo qua API DELETE /api/trips/{id}.
 *
 * Chạy: mvn test -Pe2e  (cần frontend :5173 và backend :8080 đang chạy)
 * Mật khẩu KHÔNG ghi trong code: truyền bằng biến môi trường E2E_USERA_PASSWORD
 * hoặc VM option -De2e.userA.password=...
 */
@Tag("e2e")
class TCTRIP002Test {

  private static final String BASE_URL = System.getProperty("e2e.baseUrl", "http://localhost:5173");
  private static final String EMAIL = System.getProperty("e2e.userA.email", "tranhuuloc05@gmail.com");
  private static final String PASSWORD = System.getProperty("e2e.userA.password", System.getenv("E2E_USERA_PASSWORD"));

  private static final String API_URL = System.getProperty("e2e.apiUrl", "http://localhost:8080");
  // Trang chi tiết có dạng /trips/{id}
  private static final Pattern TRIP_DETAIL_URL = Pattern.compile(".*/trips/(\\d+)(?:[/?#].*)?$");

  private static final String DESTINATION = "Ho Chi Minh";

  private WebDriver driver;
  private WebDriverWait wait;
  private String createdTripId;   // để dọn dẹp sau test

  @BeforeEach
  void setUp() {
    Assertions.assertNotNull(PASSWORD,
            "Chưa có mật khẩu user_a: đặt biến môi trường E2E_USERA_PASSWORD hoặc -De2e.userA.password=...");
    FirefoxOptions options = new FirefoxOptions();
    if (Boolean.getBoolean("e2e.headless")) options.addArguments("-headless");
    driver = new FirefoxDriver(options);
    driver.manage().window().maximize();
    wait = new WebDriverWait(driver, Duration.ofSeconds(10));
  }

  @AfterEach
  void tearDown() {
    try {
      deleteCreatedTrip();
    } finally {
      if (driver != null) driver.quit();
    }
  }

  /** Xóa chuyến đi vừa tạo bằng API, dùng JWT mà frontend đang lưu trong localStorage. */
  private void deleteCreatedTrip() {
    if (createdTripId == null || driver == null) return;
    Object token = ((JavascriptExecutor) driver).executeScript(
            "for (const v of Object.values(localStorage)) {"
                    + "  const m = String(v).match(/eyJ[\\w-]+\\.[\\w-]+\\.[\\w-]+/);"
                    + "  if (m) return m[0];"
                    + "} return null;");
    if (token == null) {
      System.out.println("Không tìm thấy token để dọn dẹp, hãy xóa tay chuyến đi id " + createdTripId);
      return;
    }
    try {
      HttpRequest req = HttpRequest.newBuilder(URI.create(API_URL + "/api/trips/" + createdTripId))
              .header("Authorization", "Bearer " + token)
              .DELETE().build();
      int status = HttpClient.newHttpClient().send(req, HttpResponse.BodyHandlers.discarding()).statusCode();
      System.out.println("Dọn dẹp: xóa chuyến đi " + createdTripId + " → HTTP " + status);
    } catch (Exception e) {
      System.out.println("Dọn dẹp thất bại, hãy xóa tay chuyến đi id " + createdTripId + ": " + e.getMessage());
    }
  }

  // ------------------------------------------------------------------ hỗ trợ

  private WebElement clickable(By by) {
    return wait.until(ExpectedConditions.elementToBeClickable(by));
  }

  /** Đăng nhập bằng user_a. Nút “Log in / Đăng nhập” tìm theo cả hai ngôn ngữ giao diện. */
  private void login() {
    driver.get(BASE_URL + "/");
    clickable(By.xpath("//a[normalize-space()='Log in' or normalize-space()='Đăng nhập']")).click();
    clickable(By.cssSelector("input[type='email'], input[name='email']")).sendKeys(EMAIL);
    driver.findElement(By.cssSelector("input[type='password']")).sendKeys(PASSWORD);
    driver.findElement(By.cssSelector("form button[type='submit']")).click();
    wait.until(ExpectedConditions.not(ExpectedConditions.urlContains("/login")));
  }

  /** Chọn một ngày trong lịch react-datepicker đang mở (chỉ ngày của tháng đang hiển thị). */
  private void pickDay(LocalDate date) {
    String css = String.format(".react-datepicker__day--%03d:not(.react-datepicker__day--outside-month)",
            date.getDayOfMonth());
    clickable(By.cssSelector(css)).click();
  }

  // ------------------------------------------------------------------ test

  @Test
  @DisplayName("TC-TRIP-002: Tạo chuyến đi qua giao diện và chuyển tới trang chi tiết của chuyến vừa tạo")
  void createTripViaUi_opensDetailPage() {
    login();

    // 1. Mở form tạo chuyến đi
    clickable(By.linkText("Plan a new trip")).click();

    // 2. Nhập điểm đến, CHỜ gợi ý hiện ra (tối đa 10 giây) rồi chọn gợi ý đầu tiên có chữ “Ho Chi Minh”
    clickable(By.cssSelector(".text-lg:nth-child(2)")).sendKeys(DESTINATION);
    clickable(By.xpath("(//*[contains(@class,'font-semibold') and contains(normalize-space(), '" + DESTINATION + "')])[1]"))
            .click();

    // 3. Chọn ngày: hôm nay → ngày mai (cùng tháng để không phải chuyển tháng trên lịch)
    LocalDate start = LocalDate.now();
    LocalDate end = start.plusDays(1).getMonth() == start.getMonth() ? start.plusDays(1) : start;
    List<WebElement> dateInputs = wait.until(ExpectedConditions.numberOfElementsToBeMoreThan(
            By.cssSelector(".react-datepicker__input-container input"), 0));
    dateInputs.get(0).click();
    pickDay(start);
    if (dateInputs.size() > 1) dateInputs.get(1).click();   // ô ngày kết thúc riêng
    pickDay(end);                                           // hoặc ngày thứ hai của lịch chọn khoảng

    // 4. Ngân sách và quyền hiển thị (mục đầu tiên: Riêng tư)
    clickable(By.cssSelector(".p-5 > .outline-none")).sendKeys("2000000");
    new Select(driver.findElement(By.cssSelector("select.appearance-none"))).selectByIndex(0);

    // 5. Tạo chuyến đi
    clickable(By.cssSelector(".tp-btn-primary")).click();

    // Mong đợi 1: chuyển tới trang chi tiết của chuyến đi vừa tạo
    wait.until(ExpectedConditions.urlMatches(TRIP_DETAIL_URL.pattern()));
    Matcher m = TRIP_DETAIL_URL.matcher(driver.getCurrentUrl());
    Assertions.assertTrue(m.matches(), "Không ở trang chi tiết chuyến đi, URL thực tế: " + driver.getCurrentUrl());
    createdTripId = m.group(1);
    wait.until(ExpectedConditions.textToBePresentInElementLocated(By.tagName("body"), DESTINATION));
  }
}