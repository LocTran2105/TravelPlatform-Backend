package hcmute.edu.vn.backend.security;

import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Chống dò mật khẩu / spam email ở các API xác thực (cửa sổ trượt, lưu trong bộ nhớ).
 *
 * - Đăng nhập: đếm số lần SAI theo email và theo IP; đăng nhập đúng thì xóa bộ đếm của email.
 * - Quên mật khẩu, đăng ký: đếm mọi lần gọi.
 * Bộ đếm mất khi khởi động lại và không chia sẻ giữa nhiều máy chủ – đủ cho đồ án một máy chủ.
 */
@Component
public class AuthRateLimiter {

    public enum Rule {
        LOGIN_EMAIL(10, Duration.ofMinutes(15)),
        LOGIN_IP(30, Duration.ofMinutes(15)),
        FORGOT_EMAIL(3, Duration.ofMinutes(15)),
        FORGOT_IP(10, Duration.ofMinutes(15)),
        REGISTER_IP(10, Duration.ofHours(1)),
        /** Dịch bài viết / bình luận bằng AI (chỉ tính lần phải gọi AI; bản dịch đã lưu thì không tính). */
        TRANSLATE(40, Duration.ofMinutes(10));

        final int max;
        final Duration window;

        Rule(int max, Duration window) {
            this.max = max;
            this.window = window;
        }
    }

    /** Vượt giới hạn; controller trả HTTP 429 kèm số phút cần chờ. */
    public static class LimitExceededException extends RuntimeException {
        private final long retryAfterSeconds;

        public LimitExceededException(long retryAfterSeconds) {
            super("Bạn thao tác quá nhiều lần. Vui lòng thử lại sau "
                    + Math.max(1, (retryAfterSeconds + 59) / 60) + " phút.");
            this.retryAfterSeconds = retryAfterSeconds;
        }

        public long getRetryAfterSeconds() {
            return retryAfterSeconds;
        }
    }

    private static final int CLEANUP_THRESHOLD = 5_000;

    private final Map<String, Deque<Instant>> hits = new ConcurrentHashMap<>();

    /** Ném LimitExceededException nếu khóa này đã chạm giới hạn (không ghi nhận thêm lượt). */
    public void check(Rule rule, String key) {
        if (key == null || key.isBlank()) return;
        Deque<Instant> history = hits.get(id(rule, key));
        if (history == null) return;
        Instant now = Instant.now();
        synchronized (history) {
            prune(history, now.minus(rule.window));
            if (history.size() >= rule.max) {
                Instant oldest = history.peekFirst();
                long wait = oldest == null ? rule.window.toSeconds()
                        : Duration.between(now, oldest.plus(rule.window)).toSeconds();
                throw new LimitExceededException(Math.max(1, wait));
            }
        }
    }

    /** Ghi nhận một lượt (lần đăng nhập sai, một lần gửi mail...). */
    public void record(Rule rule, String key) {
        if (key == null || key.isBlank()) return;
        if (hits.size() > CLEANUP_THRESHOLD) cleanup();
        Deque<Instant> history = hits.computeIfAbsent(id(rule, key), k -> new ArrayDeque<>());
        synchronized (history) {
            history.addLast(Instant.now());
        }
    }

    /** check() rồi record(): dùng cho thao tác bị đếm mọi lần gọi. */
    public void acquire(Rule rule, String key) {
        check(rule, key);
        record(rule, key);
    }

    public void reset(Rule rule, String key) {
        if (key == null) return;
        hits.remove(id(rule, key));
    }

    private static String id(Rule rule, String key) {
        return rule.name() + ':' + key.trim().toLowerCase(Locale.ROOT);
    }

    private static void prune(Deque<Instant> history, Instant from) {
        while (!history.isEmpty() && history.peekFirst().isBefore(from)) history.pollFirst();
    }

    private void cleanup() {
        Instant now = Instant.now();
        hits.entrySet().removeIf(entry -> {
            Deque<Instant> history = entry.getValue();
            synchronized (history) {
                Instant last = history.peekLast();
                // giữ lại khóa có lượt trong cửa sổ dài nhất (1 giờ)
                return last == null || last.isBefore(now.minus(Duration.ofHours(1)));
            }
        });
    }
}
