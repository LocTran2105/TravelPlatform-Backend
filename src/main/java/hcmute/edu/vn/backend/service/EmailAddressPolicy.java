package hcmute.edu.vn.backend.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.naming.NameNotFoundException;
import javax.naming.NamingException;
import javax.naming.directory.Attribute;
import javax.naming.directory.Attributes;
import javax.naming.directory.DirContext;
import javax.naming.directory.InitialDirContext;
import java.util.Arrays;
import java.util.Hashtable;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Kiểm tra email khi đăng ký tài khoản: chỉ nhận địa chỉ có thể nhận thư thật.
 *
 * Thứ tự kiểm tra: đúng cú pháp → không phải tên miền dành riêng cho ví dụ/thử nghiệm (example.com, *.test...)
 * → không phải hộp thư dùng một lần (mailinator, yopmail...) → không gõ nhầm tên miền phổ biến (gmial.com)
 * → tên miền có bản ghi DNS nhận thư (MX, hoặc A/AAAA theo RFC 5321). Bước cuối cùng chỉ báo lỗi khi DNS
 * trả lời chắc chắn là không có; mạng lỗi thì cho qua vì mã OTP gửi về hộp thư vẫn là bước xác minh chính.
 */
@Component
public class EmailAddressPolicy {

    private static final Logger log = LoggerFactory.getLogger(EmailAddressPolicy.class);

    static final int MAX_LENGTH = 254;
    static final int MAX_LOCAL_LENGTH = 64;

    /** Phần trước @: chữ, số và . _ % + - ; không bắt đầu/kết thúc bằng dấu chấm, không có hai dấu chấm liền nhau. */
    private static final Pattern LOCAL = Pattern.compile("[A-Za-z0-9_%+-]+(\\.[A-Za-z0-9_%+-]+)*");
    /** Tên miền: các nhãn chữ/số/gạch nối (không đứng đầu/cuối nhãn), đuôi cuối là chữ, ít nhất 2 ký tự. */
    private static final Pattern DOMAIN = Pattern.compile(
            "([a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z]{2,63}");

    /** Tên miền dành riêng cho tài liệu/thử nghiệm (RFC 2606, RFC 6761): không ai nhận được thư. */
    private static final Set<String> RESERVED_DOMAINS = Set.of("example.com", "example.net", "example.org");
    private static final Set<String> RESERVED_TLDS = Set.of("example", "test", "invalid", "localhost", "local");

    /** Dịch vụ hộp thư dùng một lần phổ biến. Thêm tên miền khác bằng app.auth.blocked-email-domains. */
    private static final Set<String> DISPOSABLE_DOMAINS = Set.of(
            "mailinator.com", "yopmail.com", "yopmail.fr", "10minutemail.com", "10minutemail.net",
            "guerrillamail.com", "guerrillamail.net", "guerrillamail.org", "guerrillamail.biz", "sharklasers.com",
            "grr.la", "spam4.me", "temp-mail.org", "temp-mail.io", "tempmail.com", "tempmail.dev", "tempmail.net",
            "tempmailo.com", "tempinbox.com", "tempr.email", "throwawaymail.com", "trashmail.com", "trashmail.de",
            "getnada.com", "nada.email", "maildrop.cc", "mailnesia.com", "mintemail.com", "dispostable.com",
            "fakeinbox.com", "emailondeck.com", "mohmal.com", "moakt.com", "emailfake.com", "minuteinbox.com",
            "burnermail.io", "mail.tm", "mailpoof.com", "spamgourmet.com", "inboxkitten.com", "tmail.ws",
            "mytemp.email", "33mailbox.com", "email-temp.com", "luxusmail.org", "dropmail.me", "emltmp.com",
            "tmpmail.org", "tmpmail.net", "fexbox.org", "harakirimail.com", "byom.de", "discard.email");

    /** Gõ nhầm hay gặp của các hộp thư phổ biến ở Việt Nam -> gợi ý tên miền đúng. */
    private static final Map<String, String> TYPOS = Map.ofEntries(
            Map.entry("gmial.com", "gmail.com"), Map.entry("gmai.com", "gmail.com"),
            Map.entry("gamil.com", "gmail.com"), Map.entry("gmaill.com", "gmail.com"),
            Map.entry("gmail.co", "gmail.com"), Map.entry("gmail.con", "gmail.com"),
            Map.entry("gmail.cm", "gmail.com"), Map.entry("gmail.vn", "gmail.com"),
            Map.entry("gmal.com", "gmail.com"), Map.entry("gnail.com", "gmail.com"),
            Map.entry("gmail.om", "gmail.com"), Map.entry("gmailcom", "gmail.com"),
            Map.entry("yahoo.con", "yahoo.com"), Map.entry("yaho.com", "yahoo.com"),
            Map.entry("yahooo.com", "yahoo.com"), Map.entry("hotmial.com", "hotmail.com"),
            Map.entry("hotmai.com", "hotmail.com"), Map.entry("hotmail.con", "hotmail.com"),
            Map.entry("outlok.com", "outlook.com"), Map.entry("outlook.con", "outlook.com"),
            Map.entry("icloud.con", "icloud.com"));

    /** Kết quả tra DNS theo tên miền, giữ tối đa CACHE_TTL_MS. */
    private static final long CACHE_TTL_MS = 6 * 60 * 60 * 1000L;
    private static final int CACHE_MAX = 5000;

    enum DnsVerdict { ACCEPTS_MAIL, NO_MAIL, NOT_FOUND, UNKNOWN }

    /** Tra DNS tách riêng để test thay được (không gọi mạng trong unit test). */
    @FunctionalInterface
    interface MailDomainResolver {
        DnsVerdict resolve(String domain);
    }

    private record CachedVerdict(DnsVerdict verdict, long at) {
    }

    private final DemoAccountPolicy demoAccountPolicy;
    private final Set<String> extraBlocked;
    private final boolean dnsCheck;
    private final boolean allowDemoSignup;
    private final MailDomainResolver resolver;
    private final Map<String, CachedVerdict> cache = new ConcurrentHashMap<>();

    @Autowired
    public EmailAddressPolicy(DemoAccountPolicy demoAccountPolicy,
                              @Value("${app.auth.blocked-email-domains:}") String extraBlocked,
                              @Value("${app.auth.email-dns-check:true}") boolean dnsCheck,
                              @Value("${app.auth.allow-demo-signup:false}") boolean allowDemoSignup,
                              @Value("${app.auth.email-dns-timeout-ms:2500}") int dnsTimeoutMs,
                              @Value("${app.auth.email-dns-servers:8.8.8.8,1.1.1.1}") String dnsServers) {
        this(demoAccountPolicy, extraBlocked, dnsCheck, allowDemoSignup,
                new JndiMailDomainResolver(dnsTimeoutMs, dnsServers));
    }

    EmailAddressPolicy(DemoAccountPolicy demoAccountPolicy, String extraBlocked, boolean dnsCheck,
                       boolean allowDemoSignup, MailDomainResolver resolver) {
        this.demoAccountPolicy = demoAccountPolicy;
        this.extraBlocked = Arrays.stream(extraBlocked == null ? new String[0] : extraBlocked.split(","))
                .map(d -> d.trim().toLowerCase(Locale.ROOT).replaceFirst("^@", ""))
                .filter(d -> !d.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
        this.dnsCheck = dnsCheck;
        this.allowDemoSignup = allowDemoSignup;
        this.resolver = resolver;
    }

    /** Email đã cắt khoảng trắng, tên miền viết thường (phần trước @ giữ nguyên). */
    public static String normalize(String email) {
        if (email == null) return "";
        String trimmed = email.trim();
        int at = trimmed.lastIndexOf('@');
        if (at < 0) return trimmed;
        return trimmed.substring(0, at) + "@" + trimmed.substring(at + 1).toLowerCase(Locale.ROOT);
    }

    /**
     * true nếu email thuộc tên miền demo và cấu hình cho phép đăng ký tài khoản demo (chỉ bật khi seed dữ liệu
     * trên máy dev, ALLOW_DEMO_SIGNUP=true). Tài khoản này không cần OTP.
     */
    public boolean isAllowedDemoSignup(String email) {
        return allowDemoSignup && demoAccountPolicy.isDemoEmail(email);
    }

    /** Ném Exception với thông báo tiếng Việt nếu email không dùng để đăng ký được. Nhận email đã normalize. */
    public void requireDeliverable(String email) throws Exception {
        if (email == null || email.isEmpty()) {
            throw new Exception("Vui lòng nhập email");
        }
        if (isAllowedDemoSignup(email)) {
            return;
        }
        int at = email.lastIndexOf('@');
        if (email.length() > MAX_LENGTH || at <= 0 || at == email.length() - 1) {
            throw new Exception("Email không hợp lệ");
        }
        String local = email.substring(0, at);
        String domain = email.substring(at + 1);
        if (local.length() > MAX_LOCAL_LENGTH || !LOCAL.matcher(local).matches()
                || !DOMAIN.matcher(domain).matches()) {
            throw new Exception("Email không hợp lệ");
        }

        String suggestion = TYPOS.get(domain);
        if (suggestion != null) {
            throw new Exception("Tên miền email có vẻ bị gõ nhầm. Có phải bạn muốn nhập " + local + "@" + suggestion + "?");
        }
        if (isReserved(domain) || demoAccountPolicy.isDemoEmail(email)) {
            throw new Exception("Vui lòng dùng email thật của bạn, không dùng email thử nghiệm");
        }
        if (matchesAny(domain, DISPOSABLE_DOMAINS) || matchesAny(domain, extraBlocked)) {
            throw new Exception("Không nhận email tạm thời (dùng một lần). Vui lòng dùng email thật của bạn");
        }
        if (dnsCheck) {
            DnsVerdict verdict = lookup(domain);
            if (verdict == DnsVerdict.NOT_FOUND) {
                throw new Exception("Tên miền email không tồn tại. Vui lòng kiểm tra lại email");
            }
            if (verdict == DnsVerdict.NO_MAIL) {
                throw new Exception("Tên miền email này không nhận được thư. Vui lòng dùng email khác");
            }
        }
    }

    private static boolean isReserved(String domain) {
        if (RESERVED_DOMAINS.stream().anyMatch(d -> domain.equals(d) || domain.endsWith("." + d))) return true;
        String tld = domain.substring(domain.lastIndexOf('.') + 1);
        return RESERVED_TLDS.contains(tld);
    }

    private static boolean matchesAny(String domain, Set<String> list) {
        return list.stream().anyMatch(d -> domain.equals(d) || domain.endsWith("." + d));
    }

    private DnsVerdict lookup(String domain) {
        long now = System.currentTimeMillis();
        CachedVerdict cached = cache.get(domain);
        if (cached != null && now - cached.at() < CACHE_TTL_MS) {
            return cached.verdict();
        }
        DnsVerdict verdict = resolver.resolve(domain);
        if (verdict != DnsVerdict.UNKNOWN) { // lỗi mạng thì không ghi nhớ, lần sau tra lại
            if (cache.size() >= CACHE_MAX) cache.clear();
            cache.put(domain, new CachedVerdict(verdict, now));
        }
        return verdict;
    }

    /**
     * Tra MX rồi A/AAAA qua JNDI DNS có sẵn trong JDK (không thêm thư viện).
     * Mặc định hỏi DNS công cộng thay vì DNS của nhà mạng: một số nhà mạng trả địa chỉ quảng cáo cho tên miền
     * không tồn tại (NXDOMAIN hijacking), khiến tên miền gõ bừa vẫn có vẻ "nhận thư". Để trống thì dùng DNS hệ thống.
     */
    static final class JndiMailDomainResolver implements MailDomainResolver {

        private final int timeoutMs;
        /** "dns://8.8.8.8 dns://1.1.1.1" (JNDI thử lần lượt), hoặc null = DNS hệ thống. */
        private final String providerUrl;

        JndiMailDomainResolver(int timeoutMs, String servers) {
            this.timeoutMs = Math.max(500, timeoutMs);
            String url = Arrays.stream(servers == null ? new String[0] : servers.split(","))
                    .map(String::trim)
                    .filter(h -> !h.isEmpty())
                    .map(h -> "dns://" + h)
                    .collect(Collectors.joining(" "));
            this.providerUrl = url.isEmpty() ? null : url;
        }

        @Override
        public DnsVerdict resolve(String domain) {
            Hashtable<String, String> env = new Hashtable<>();
            env.put("java.naming.factory.initial", "com.sun.jndi.dns.DnsContextFactory");
            env.put("com.sun.jndi.dns.timeout.initial", String.valueOf(timeoutMs));
            env.put("com.sun.jndi.dns.timeout.retries", "1");
            if (providerUrl != null) {
                env.put("java.naming.provider.url", providerUrl);
            }
            DirContext ctx = null;
            try {
                ctx = new InitialDirContext(env);
                // Hỏi TỪNG loại bản ghi: xin nhiều loại một lúc thì JNDI gửi truy vấn ANY, nhiều DNS (router,
                // RFC 8482) bỏ qua nên request treo tới hết timeout.
                Attribute mx = record(ctx, domain, "MX");
                if (mx != null && mx.size() > 0) {
                    // Null MX (RFC 7505): "0 ." nghĩa là tên miền tuyên bố không nhận thư
                    if (mx.size() == 1 && isNullMx(String.valueOf(mx.get()))) {
                        return DnsVerdict.NO_MAIL;
                    }
                    return DnsVerdict.ACCEPTS_MAIL;
                }
                // Không có MX: thư được gửi thẳng tới địa chỉ A/AAAA của tên miền (RFC 5321 mục 5.1)
                for (String type : new String[]{"A", "AAAA"}) {
                    Attribute address = record(ctx, domain, type);
                    if (address != null && address.size() > 0) {
                        return DnsVerdict.ACCEPTS_MAIL;
                    }
                }
                return DnsVerdict.NO_MAIL;
            } catch (NameNotFoundException e) {
                return DnsVerdict.NOT_FOUND;
            } catch (NamingException | RuntimeException e) {
                log.warn("Không tra được DNS cho tên miền email {}: {}", domain, e.toString());
                return DnsVerdict.UNKNOWN;
            } finally {
                if (ctx != null) {
                    try {
                        ctx.close();
                    } catch (NamingException ignored) {
                        // đóng context DNS lỗi không ảnh hưởng kết quả
                    }
                }
            }
        }

        private static Attribute record(DirContext ctx, String domain, String type) throws NamingException {
            // Tên tuyệt đối (dấu chấm cuối): không ghép thêm hậu tố tìm kiếm của máy
            Attributes attrs = ctx.getAttributes(domain + ".", new String[]{type});
            return attrs.get(type);
        }

        static boolean isNullMx(String record) {
            String[] parts = record.trim().split("\\s+");
            return parts.length == 2 && parts[0].equals("0") && parts[1].equals(".");
        }
    }
}
