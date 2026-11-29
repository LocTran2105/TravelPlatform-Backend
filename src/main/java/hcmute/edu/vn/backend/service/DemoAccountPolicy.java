package hcmute.edu.vn.backend.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Tài khoản demo (partner seed, tài khoản thử): email thuộc các tên miền trong
 * app.auth.demo-email-domains (biến DEMO_EMAIL_DOMAINS) không cần xác minh email bằng OTP.
 *
 * Mặc định là example.com – tên miền dành riêng cho ví dụ (RFC 2606), không ai nhận được thư,
 * nên không thể là email thật của người dùng. Khi chạy thật cho người dùng ngoài, đặt
 * DEMO_EMAIL_DOMAINS= (để trống) để mọi tài khoản đều phải xác minh.
 */
@Component
public class DemoAccountPolicy {

    private final Set<String> domains;

    public DemoAccountPolicy(@Value("${app.auth.demo-email-domains:example.com}") String domains) {
        this.domains = Arrays.stream(domains == null ? new String[0] : domains.split(","))
                .map(d -> d.trim().toLowerCase(Locale.ROOT).replaceFirst("^@", ""))
                .filter(d -> !d.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
    }

    /** a@example.com và a@sub.example.com đều là demo; a@notexample.com thì không. */
    public boolean isDemoEmail(String email) {
        if (email == null || domains.isEmpty()) return false;
        int at = email.lastIndexOf('@');
        if (at < 0) return false;
        String host = email.substring(at + 1).trim().toLowerCase(Locale.ROOT);
        return domains.stream().anyMatch(d -> host.equals(d) || host.endsWith("." + d));
    }
}
