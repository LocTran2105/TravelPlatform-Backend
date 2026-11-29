package hcmute.edu.vn.backend.security;

import hcmute.edu.vn.backend.security.AuthRateLimiter.LimitExceededException;
import hcmute.edu.vn.backend.security.AuthRateLimiter.Rule;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AuthRateLimiterTest {

    @Test
    void chanSauKhiSaiQuaSoLanChoPhep() {
        AuthRateLimiter limiter = new AuthRateLimiter();
        for (int i = 0; i < 10; i++) {
            limiter.check(Rule.LOGIN_EMAIL, "a@b.com");
            limiter.record(Rule.LOGIN_EMAIL, "a@b.com");
        }
        LimitExceededException e = assertThrows(LimitExceededException.class,
                () -> limiter.check(Rule.LOGIN_EMAIL, "a@b.com"));
        assertTrue(e.getRetryAfterSeconds() > 0);
        assertTrue(e.getMessage().contains("phút"));
    }

    @Test
    void khongPhanBietHoaThuongVaEmailKhacKhongBiAnhHuong() {
        AuthRateLimiter limiter = new AuthRateLimiter();
        for (int i = 0; i < 10; i++) limiter.record(Rule.LOGIN_EMAIL, "A@B.com ");
        assertThrows(LimitExceededException.class, () -> limiter.check(Rule.LOGIN_EMAIL, "a@b.com"));
        assertDoesNotThrow(() -> limiter.check(Rule.LOGIN_EMAIL, "khac@b.com"));
        // cùng chuỗi nhưng khác quy tắc thì đếm riêng
        assertDoesNotThrow(() -> limiter.check(Rule.FORGOT_EMAIL, "a@b.com"));
    }

    @Test
    void dangNhapDungThiXoaBoDem() {
        AuthRateLimiter limiter = new AuthRateLimiter();
        for (int i = 0; i < 10; i++) limiter.record(Rule.LOGIN_EMAIL, "a@b.com");
        limiter.reset(Rule.LOGIN_EMAIL, "a@b.com");
        assertDoesNotThrow(() -> limiter.check(Rule.LOGIN_EMAIL, "a@b.com"));
    }

    @Test
    void acquireDemMoiLanGoi() {
        AuthRateLimiter limiter = new AuthRateLimiter();
        limiter.acquire(Rule.FORGOT_EMAIL, "x@y.com");
        limiter.acquire(Rule.FORGOT_EMAIL, "x@y.com");
        limiter.acquire(Rule.FORGOT_EMAIL, "x@y.com");
        assertThrows(LimitExceededException.class, () -> limiter.acquire(Rule.FORGOT_EMAIL, "x@y.com"));
    }

    @Test
    void khoaRongKhongBiChan() {
        AuthRateLimiter limiter = new AuthRateLimiter();
        for (int i = 0; i < 50; i++) limiter.acquire(Rule.REGISTER_IP, null);
        assertDoesNotThrow(() -> limiter.acquire(Rule.REGISTER_IP, ""));
    }
}
