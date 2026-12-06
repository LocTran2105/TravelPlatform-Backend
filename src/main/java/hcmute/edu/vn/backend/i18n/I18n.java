package hcmute.edu.vn.backend.i18n;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Dịch thông báo trả cho người dùng sang ngôn ngữ của request (header Accept-Language, frontend gửi "vi" hoặc "en").
 *
 * Code vẫn viết câu tiếng Việt như cũ; bản tiếng Anh nằm trong resources/i18n/messages_en.txt, mỗi dòng
 *   Câu tiếng Việt => English sentence
 * Phần ghép động dùng {0}, {1}...: "Mật khẩu cần ít nhất {0} ký tự. => Password must be at least {0} characters."
 * Giá trị khớp vào {n} cũng được dịch tiếp (vd. "Lỗi: {0}" bọc một câu khác).
 * Câu chưa có trong từ điển giữ nguyên tiếng Việt, nên thêm bản dịch dần không làm hỏng gì.
 *
 * Ngoài request (luồng nền gửi mail...) hoặc request không xin tiếng Anh: luôn là tiếng Việt,
 * không phụ thuộc ngôn ngữ mặc định của máy chủ.
 */
public final class I18n {

    private static final Logger log = LoggerFactory.getLogger(I18n.class);
    private static final String DICTIONARY = "i18n/messages_en.txt";
    private static final String SEPARATOR = "=>";
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{(\\d+)}");
    private static final int MAX_DEPTH = 3;

    public static final Locale VIETNAMESE = Locale.forLanguageTag("vi");

    private record Template(Pattern pattern, List<Integer> order, String english, int literalLength) {}

    private static final Map<String, String> EXACT = new HashMap<>();
    private static final List<Template> TEMPLATES = new ArrayList<>();

    static {
        load();
    }

    private I18n() {
    }

    /** Request hiện tại có xin tiếng Anh không (ngôn ngữ ưu tiên cao nhất trong vi/en). */
    public static boolean isEnglish() {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (!(attributes instanceof ServletRequestAttributes servlet)) return false;
        return isEnglish(servlet.getRequest());
    }

    public static boolean isEnglish(HttpServletRequest request) {
        String header = request == null ? null : request.getHeader("Accept-Language");
        if (header == null || header.isBlank()) return false;
        try {
            for (Locale.LanguageRange range : Locale.LanguageRange.parse(header)) {
                String tag = range.getRange().toLowerCase(Locale.ROOT);
                if (tag.startsWith("en")) return true;
                if (tag.startsWith("vi")) return false;
            }
        } catch (IllegalArgumentException ignored) {
            // header sai cú pháp: dùng tiếng Việt
        }
        return false;
    }

    /** Dịch theo ngôn ngữ của request hiện tại. */
    public static String tr(String message) {
        return isEnglish() ? toEnglish(message) : message;
    }

    /** Dịch sang tiếng Anh nếu có trong từ điển, không có thì trả lại nguyên câu. */
    public static String toEnglish(String message) {
        return translate(message, 0);
    }

    private static String translate(String message, int depth) {
        if (message == null || message.isBlank() || depth > MAX_DEPTH) return message;
        // Chữ Việt có thể là dạng dựng sẵn hoặc tổ hợp (tùy bộ gõ): đưa về một dạng trước khi so
        String trimmed = Normalizer.normalize(message.strip(), Normalizer.Form.NFC);
        String exact = EXACT.get(trimmed);
        if (exact != null) return exact;
        for (Template template : TEMPLATES) {
            Matcher matcher = template.pattern().matcher(trimmed);
            if (!matcher.matches()) continue;
            String result = template.english();
            for (int i = 0; i < template.order().size(); i++) {
                String value = translate(matcher.group(i + 1), depth + 1);
                result = result.replace("{" + template.order().get(i) + "}", value);
            }
            return result;
        }
        return message;
    }

    private static void load() {
        try (InputStream in = I18n.class.getClassLoader().getResourceAsStream(DICTIONARY)) {
            if (in == null) {
                log.warn("Không tìm thấy từ điển {}", DICTIONARY);
                return;
            }
            BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            String line;
            int lineNo = 0;
            while ((line = reader.readLine()) != null) {
                lineNo++;
                String text = line.strip();
                if (text.isEmpty() || text.startsWith("#")) continue;
                int at = text.indexOf(SEPARATOR);
                if (at <= 0) {
                    log.warn("{} dòng {}: thiếu '{}'", DICTIONARY, lineNo, SEPARATOR);
                    continue;
                }
                add(Normalizer.normalize(text.substring(0, at).strip(), Normalizer.Form.NFC),
                        text.substring(at + SEPARATOR.length()).strip());
            }
            // Mẫu nhiều chữ cố định hơn được thử trước (cụ thể hơn)
            TEMPLATES.sort(Comparator.comparingInt(Template::literalLength).reversed());
        } catch (IOException e) {
            log.warn("Không đọc được từ điển {}", DICTIONARY, e);
        }
    }

    private static void add(String vietnamese, String english) {
        Matcher placeholders = PLACEHOLDER.matcher(vietnamese);
        if (!placeholders.find()) {
            EXACT.put(vietnamese, english);
            return;
        }
        placeholders.reset();
        StringBuilder regex = new StringBuilder("^");
        List<Integer> order = new ArrayList<>();
        int last = 0;
        int literal = 0;
        while (placeholders.find()) {
            String part = vietnamese.substring(last, placeholders.start());
            regex.append(Pattern.quote(part)).append("(.+?)");
            literal += part.length();
            order.add(Integer.parseInt(placeholders.group(1)));
            last = placeholders.end();
        }
        String tail = vietnamese.substring(last);
        regex.append(Pattern.quote(tail)).append('$');
        literal += tail.length();
        TEMPLATES.add(new Template(Pattern.compile(regex.toString(), Pattern.DOTALL), order, english, literal));
    }
}
