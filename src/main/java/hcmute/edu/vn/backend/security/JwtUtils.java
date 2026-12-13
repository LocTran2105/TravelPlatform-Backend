package hcmute.edu.vn.backend.security;

import io.jsonwebtoken.*;
import io.jsonwebtoken.security.Keys;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.security.SecureRandom;
import java.util.Date;

/**
 * Tạo và kiểm tra JWT.
 *
 * Khóa ký lấy từ biến môi trường JWT_SECRET (file .env), KHÔNG để trong code: ai có khóa là tự ký được
 * token đăng nhập vào bất kỳ tài khoản nào. Chưa cấu hình thì sinh khóa ngẫu nhiên cho lần chạy này
 * (chỉ để máy dev không bị chặn) – khởi động lại backend thì mọi người phải đăng nhập lại.
 */
@Component
public class JwtUtils {

    private static final Logger log = LoggerFactory.getLogger(JwtUtils.class);
    /** HS256 cần khóa tối thiểu 256 bit. */
    private static final int MIN_SECRET_BYTES = 32;

    private final Key signingKey;
    private final long jwtExpirationMs;

    public JwtUtils(@Value("${app.jwt.secret:}") String jwtSecret,
                    @Value("${app.jwt.expiration-ms:86400000}") long jwtExpirationMs,
                    @Value("${app.jwt.require-secret:false}") boolean requireSecret) {
        this.jwtExpirationMs = jwtExpirationMs;
        if (jwtSecret == null || jwtSecret.isBlank()) {
            if (requireSecret) {
                // Profile prod: khóa ngẫu nhiên làm mọi người bị đăng xuất mỗi lần deploy, nên dừng hẳn để sửa cấu hình
                throw new IllegalStateException("Thiếu JWT_SECRET (chuỗi ngẫu nhiên >= " + MIN_SECRET_BYTES
                        + " ký tự) trong file .env của server.");
            }
            byte[] random = new byte[64];
            new SecureRandom().nextBytes(random);
            this.signingKey = Keys.hmacShaKeyFor(random);
            log.warn("Chưa cấu hình JWT_SECRET: dùng khóa ngẫu nhiên tạm thời, khởi động lại backend sẽ phải đăng nhập lại. "
                    + "Thêm JWT_SECRET (chuỗi ngẫu nhiên >= 32 ký tự) vào file .env.");
            return;
        }
        byte[] bytes = jwtSecret.trim().getBytes(StandardCharsets.UTF_8);
        if (bytes.length < MIN_SECRET_BYTES) {
            throw new IllegalStateException("JWT_SECRET quá ngắn: cần ít nhất " + MIN_SECRET_BYTES + " ký tự.");
        }
        this.signingKey = Keys.hmacShaKeyFor(bytes);
    }

    // Hàm tạo Token từ email của user
    public String generateJwtTokenFromEmail(String email) {
        Date now = new Date();
        return Jwts.builder()
                .setSubject(email)
                .setIssuedAt(now)
                .setExpiration(new Date(now.getTime() + jwtExpirationMs))
                .signWith(signingKey, SignatureAlgorithm.HS256)
                .compact();
    }

    // Hàm lấy Email từ Token
    public String getEmailFromToken(String token) {
        return Jwts.parserBuilder().setSigningKey(signingKey).build()
                .parseClaimsJws(token).getBody().getSubject();
    }

    /** Thời điểm phát hành token (độ chính xác giây). */
    public Date getIssuedAtFromToken(String token) {
        return Jwts.parserBuilder().setSigningKey(signingKey).build()
                .parseClaimsJws(token).getBody().getIssuedAt();
    }

    // Hàm kiểm tra Token có hợp lệ không
    public boolean validateJwtToken(String authToken) {
        try {
            Jwts.parserBuilder().setSigningKey(signingKey).build().parseClaimsJws(authToken);
            return true;
        } catch (JwtException | IllegalArgumentException e) {
            log.debug("Token không hợp lệ: {}", e.getMessage());
        }
        return false;
    }
}
