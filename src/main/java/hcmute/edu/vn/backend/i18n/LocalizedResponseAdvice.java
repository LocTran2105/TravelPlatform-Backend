package hcmute.edu.vn.backend.i18n;

import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

import java.lang.reflect.Constructor;
import java.lang.reflect.RecordComponent;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Dịch thông báo trong mọi response trước khi gửi đi, khi request xin tiếng Anh (Accept-Language: en).
 * Nhờ vậy các chỗ `throw new ...("câu tiếng Việt")`, `body("...")`, `Map.of("message", ...)` không phải sửa.
 *
 * Chỉ đụng tới phần là thông báo hệ thống:
 *   - body là chuỗi (vd. ResponseEntity.badRequest().body("Lỗi: ..."))
 *   - trường "message" / "error" ở cấp ngoài cùng của Map hoặc record (vd. CodeSentResponse)
 *   - thuộc tính "message" và detail của ProblemDetail
 * Dữ liệu người dùng (tên chuyến đi, bài viết...) không bao giờ bị dịch.
 */
@RestControllerAdvice
public class LocalizedResponseAdvice implements ResponseBodyAdvice<Object> {

    private static final Set<String> MESSAGE_KEYS = Set.of("message", "error");

    @Override
    public boolean supports(MethodParameter returnType, Class<? extends HttpMessageConverter<?>> converterType) {
        return true;
    }

    @Override
    public Object beforeBodyWrite(Object body, MethodParameter returnType, MediaType selectedContentType,
                                  Class<? extends HttpMessageConverter<?>> selectedConverterType,
                                  ServerHttpRequest request, ServerHttpResponse response) {
        if (body == null || !wantsEnglish(request)) return body;
        if (body instanceof String text) return I18n.toEnglish(text);
        if (body instanceof ProblemDetail problem) return translateProblem(problem);
        if (body instanceof Map<?, ?> map) return translateMap(map);
        if (body.getClass().isRecord()) return translateRecord(body);
        return body;
    }

    private static boolean wantsEnglish(ServerHttpRequest request) {
        if (request instanceof ServletServerHttpRequest servlet) return I18n.isEnglish(servlet.getServletRequest());
        return I18n.isEnglish();
    }

    private static ProblemDetail translateProblem(ProblemDetail problem) {
        if (problem.getDetail() != null) problem.setDetail(I18n.toEnglish(problem.getDetail()));
        Map<String, Object> properties = problem.getProperties();
        if (properties != null && properties.get("message") instanceof String message) {
            problem.setProperty("message", I18n.toEnglish(message));
        }
        return problem;
    }

    private static Object translateMap(Map<?, ?> map) {
        boolean changed = false;
        Map<Object, Object> copy = new LinkedHashMap<>(map); // Map.of(...) không sửa được: luôn trả bản sao
        for (String key : MESSAGE_KEYS) {
            if (copy.get(key) instanceof String value) {
                String translated = I18n.toEnglish(value);
                if (!Objects.equals(translated, value)) {
                    copy.put(key, translated);
                    changed = true;
                }
            }
        }
        return changed ? copy : map;
    }

    /** Record có thành phần String "message": tạo bản mới với câu đã dịch. */
    private static Object translateRecord(Object record) {
        RecordComponent[] components = record.getClass().getRecordComponents();
        Object[] values = new Object[components.length];
        Class<?>[] types = new Class<?>[components.length];
        boolean changed = false;
        try {
            for (int i = 0; i < components.length; i++) {
                RecordComponent component = components[i];
                types[i] = component.getType();
                values[i] = component.getAccessor().invoke(record);
                if (MESSAGE_KEYS.contains(component.getName()) && values[i] instanceof String value) {
                    String translated = I18n.toEnglish(value);
                    if (!Objects.equals(translated, value)) {
                        values[i] = translated;
                        changed = true;
                    }
                }
            }
            if (!changed) return record;
            Constructor<?> constructor = record.getClass().getDeclaredConstructor(types);
            constructor.setAccessible(true);
            return constructor.newInstance(values);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return record; // không dựng lại được thì gửi bản gốc, không làm hỏng response
        }
    }
}
