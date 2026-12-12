package hcmute.edu.vn.backend.e2e;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.TestInfo;
import org.openqa.selenium.By;
import org.openqa.selenium.JavascriptExecutor;
import org.openqa.selenium.OutputType;
import org.openqa.selenium.TakesScreenshot;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.firefox.FirefoxDriver;
import org.openqa.selenium.firefox.FirefoxOptions;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.WebDriverWait;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Nền chung cho kiểm thử E2E (Selenium + Firefox) trên MÔI TRƯỜNG KIỂM THỬ RIÊNG:
 * frontend :5174 trỏ tới backend kiểm thử :8081 (CSDL travelplatform_e2e_test, tài khoản cố định do api-tests/seed.js tạo,
 * hộp thư giả lập :1080). Khởi động cả môi trường bằng: bash api-tests/run-e2e-tests.sh
 *
 * Giao diện được ép sang tiếng Việt (intl.accept_languages = vi) để selector theo chữ ổn định.
 * Mỗi test lưu ảnh chụp màn hình cuối vào target/e2e-screenshots/ làm bằng chứng.
 */
public abstract class E2ESupport {

    protected static final String BASE_URL = System.getProperty("e2e.baseUrl", "http://localhost:5174");
    protected static final String API_URL = System.getProperty("e2e.apiUrl", "http://localhost:8081");
    protected static final String MAIL_URL = System.getProperty("e2e.mailUrl", "http://localhost:1080");
    /** Mật khẩu chung của các tài khoản cố định trong CSDL kiểm thử (api-tests/seed.js), không phải tài khoản thật. */
    protected static final String PASSWORD = System.getProperty("e2e.fixturePassword", "Passw0rd!");

    protected static final String USER_A = "user.a@example.com";
    protected static final String USER_B = "user.b@example.com";
    protected static final String USER_C = "user.c@example.com";
    protected static final String MOD_1 = "mod.1@example.com";

    private static final HttpClient HTTP = HttpClient.newHttpClient();

    protected WebDriver driver;
    protected WebDriverWait wait;
    private String testName;

    @BeforeEach
    void startBrowser(TestInfo info) {
        testName = info.getTestClass().map(Class::getSimpleName).orElse("e2e") + "-"
                + info.getTestMethod().map(m -> m.getName()).orElse("test");
        FirefoxOptions options = new FirefoxOptions();
        options.addPreference("intl.accept_languages", "vi-VN, vi");
        if (Boolean.parseBoolean(System.getProperty("e2e.headless", "true"))) options.addArguments("-headless");
        driver = new FirefoxDriver(options);
        driver.manage().window().setSize(new org.openqa.selenium.Dimension(1440, 1000));
        wait = new WebDriverWait(driver, Duration.ofSeconds(15));
    }

    @AfterEach
    void stopBrowser() {
        if (driver == null) return;
        try {
            Path dir = Path.of("target", "e2e-screenshots");
            Files.createDirectories(dir);
            Path shot = ((TakesScreenshot) driver).getScreenshotAs(OutputType.FILE).toPath();
            Files.copy(shot, dir.resolve(testName + ".png"), StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception e) {
            System.out.println("Không chụp được màn hình: " + e.getMessage());
        } finally {
            driver.quit();
        }
    }

    // ------------------------------------------------------------------ giao diện

    protected WebElement clickable(By by) {
        return wait.until(ExpectedConditions.elementToBeClickable(by));
    }

    protected WebElement visible(By by) {
        return wait.until(ExpectedConditions.visibilityOfElementLocated(by));
    }

    /** Nút / liên kết có đúng dòng chữ (bỏ khoảng trắng thừa). */
    protected static By button(String text) {
        return By.xpath("//button[normalize-space()=" + xpathLiteral(text) + "]");
    }

    protected static By buttonContaining(String text) {
        return By.xpath("//button[contains(normalize-space(), " + xpathLiteral(text) + ")]");
    }

    protected void waitForText(String text) {
        wait.until(ExpectedConditions.textToBePresentInElementLocated(By.tagName("body"), text));
    }

    protected String bodyText() {
        return driver.findElement(By.tagName("body")).getText();
    }

    protected Object js(String script, Object... args) {
        return ((JavascriptExecutor) driver).executeScript(script, args);
    }

    /** Gán giá trị cho input do React quản lý (vd. type="date") và phát sự kiện input/change. */
    protected void setReactValue(WebElement input, String value) {
        js("const el = arguments[0];"
                + "const setter = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value').set;"
                + "setter.call(el, arguments[1]);"
                + "el.dispatchEvent(new Event('input', { bubbles: true }));"
                + "el.dispatchEvent(new Event('change', { bubbles: true }));", input, value);
    }

    /** Đăng nhập qua trang /login bằng giao diện; chờ rời khỏi trang đăng nhập. */
    protected void loginUi(String email) {
        driver.get(BASE_URL + "/login");
        WebElement emailInput = clickable(By.cssSelector("form input[type='email']"));
        emailInput.clear();
        emailInput.sendKeys(email);
        WebElement pw = driver.findElement(By.cssSelector("form input[type='password']"));
        pw.clear();
        pw.sendKeys(PASSWORD);
        driver.findElement(By.cssSelector("form button[type='submit']")).click();
        wait.until(ExpectedConditions.not(ExpectedConditions.urlContains("/login")));
        wait.until(d -> js("return localStorage.getItem('token')") != null);
        wait.until(d -> "complete".equals(js("return document.readyState")));
    }

    /**
     * Mở một trang của app theo đường dẫn (vd. "/trips/5") và chắc chắn trình duyệt đã tới đúng trang.
     * Khi máy chậm, lệnh mở trang ngay sau khi đăng nhập đôi khi không có hiệu lực (trình duyệt vẫn ở /home),
     * nên kiểm tra lại đường dẫn và mở lại tối đa 3 lần.
     */
    protected void openPage(String path) {
        for (int attempt = 0; attempt < 3; attempt++) {
            driver.get(BASE_URL + path);
            try {
                new WebDriverWait(driver, Duration.ofSeconds(5))
                        .until(d -> path.equals(js("return window.location.pathname + window.location.search")));
                return;
            } catch (org.openqa.selenium.TimeoutException retry) {
                // chưa tới đúng trang: mở lại
            }
        }
        Assertions.fail("Không mở được trang " + path + ", trình duyệt đang ở " + driver.getCurrentUrl());
    }

    /** Đăng xuất bằng menu tài khoản (nút avatar → “Đăng xuất”). */
    protected void logoutUi() {
        clickable(By.cssSelector("button[aria-haspopup='menu'][title]")).click();
        clickable(By.xpath("//*[@role='menu']//button[normalize-space()='Đăng xuất']")).click();
        wait.until(d -> js("return localStorage.getItem('token')") == null);
    }

    // ------------------------------------------------------------------ API (chuẩn bị dữ liệu / kiểm tra phía máy chủ)

    protected record ApiResponse(int status, String body) { }

    protected static ApiResponse api(String method, String path, String token, String jsonBody) {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(API_URL + path))
                .header("Accept-Language", "vi")
                .timeout(Duration.ofSeconds(30));
        if (token != null) b.header("Authorization", "Bearer " + token);
        if (jsonBody != null) {
            b.header("Content-Type", "application/json");
            b.method(method, HttpRequest.BodyPublishers.ofString(jsonBody, StandardCharsets.UTF_8));
        } else {
            b.method(method, HttpRequest.BodyPublishers.noBody());
        }
        return send(b.build());
    }

    /** POST multipart/form-data chỉ gồm các trường chữ (vd. đăng bài viết không ảnh). */
    protected static ApiResponse apiMultipart(String path, String token, String... nameValues) {
        String boundary = "----e2e" + UUID.randomUUID();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i + 1 < nameValues.length; i += 2) {
            sb.append("--").append(boundary).append("\r\n")
              .append("Content-Disposition: form-data; name=\"").append(nameValues[i]).append("\"\r\n")
              .append("Content-Type: text/plain; charset=UTF-8\r\n\r\n")
              .append(nameValues[i + 1]).append("\r\n");
        }
        sb.append("--").append(boundary).append("--\r\n");
        HttpRequest req = HttpRequest.newBuilder(URI.create(API_URL + path))
                .header("Authorization", "Bearer " + token)
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(HttpRequest.BodyPublishers.ofString(sb.toString(), StandardCharsets.UTF_8))
                .build();
        return send(req);
    }

    private static ApiResponse send(HttpRequest req) {
        try {
            HttpResponse<String> res = HTTP.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            return new ApiResponse(res.statusCode(), res.body());
        } catch (IOException | InterruptedException e) {
            throw new IllegalStateException("Không gọi được " + req.uri() + ": " + e.getMessage(), e);
        }
    }

    protected static String apiToken(String email) {
        ApiResponse res = api("POST", "/api/auth/login", null,
                "{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\"}");
        Assertions.assertEquals(200, res.status(), "Đăng nhập API thất bại cho " + email + ": " + res.body());
        return jsonString(res.body(), "token");
    }

    /** Tạo chuyến đi qua API (điều kiện trước của test), trả về id. */
    protected static long createTrip(String token, String title, String start, String end) {
        ApiResponse res = api("POST", "/api/trips", token,
                "{\"title\":" + jsonQuote(title) + ",\"destination\":\"Đà Lạt\",\"startDate\":\"" + start
                        + "\",\"endDate\":\"" + end + "\"}");
        Assertions.assertEquals(200, res.status(), "Tạo chuyến đi thất bại: " + res.body());
        return jsonLong(res.body(), "id");
    }

    /** Thư mới nhất gửi tới email trong hộp thư giả lập (chuỗi JSON thô). */
    protected static String mailbox(String email) {
        HttpRequest req = HttpRequest.newBuilder(URI.create(MAIL_URL + "/messages?to="
                + URLEncoder.encode(email, StandardCharsets.UTF_8))).GET().build();
        return send(req).body();
    }

    // ------------------------------------------------------------------ JSON tối giản (đủ cho vài trường phẳng)

    protected static String jsonString(String json, String field) {
        Matcher m = Pattern.compile("\"" + Pattern.quote(field) + "\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(json);
        Assertions.assertTrue(m.find(), "Không có trường " + field + " trong " + json);
        return m.group(1);
    }

    protected static long jsonLong(String json, String field) {
        Matcher m = Pattern.compile("\"" + Pattern.quote(field) + "\"\\s*:\\s*(\\d+)").matcher(json);
        Assertions.assertTrue(m.find(), "Không có trường " + field + " trong " + json);
        return Long.parseLong(m.group(1));
    }

    protected static String jsonQuote(String s) {
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    private static String xpathLiteral(String s) {
        if (!s.contains("'")) return "'" + s + "'";
        return "concat('" + s.replace("'", "', \"'\", '") + "')";
    }
}
