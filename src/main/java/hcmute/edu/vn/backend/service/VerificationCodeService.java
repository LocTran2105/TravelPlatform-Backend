package hcmute.edu.vn.backend.service;

import hcmute.edu.vn.backend.dto.EmailVerificationDtos.CodeSentResponse;
import hcmute.edu.vn.backend.entity.EmailVerificationCode;
import hcmute.edu.vn.backend.entity.User;
import hcmute.edu.vn.backend.repository.EmailVerificationCodeRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;

/**
 * Mã xác nhận 6 số gửi qua email, dùng chung cho đăng ký và đổi mật khẩu.
 * - Hết hạn sau {@value #CODE_TTL_MINUTES} phút, gửi lại cách nhau tối thiểu {@value #RESEND_COOLDOWN_SECONDS} giây.
 * - Sai {@value #MAX_ATTEMPTS} lần thì mã bị vô hiệu, phải gửi mã mới.
 * - Chỉ lưu BCrypt của mã; mã gốc chỉ có trong email.
 *
 * Lưu ý giao dịch: các lỗi ở đây là checked Exception nên nếu hàm gọi có @Transactional (mặc định)
 * thì số lần nhập sai vẫn được lưu lại trước khi báo lỗi.
 */
@Service
public class VerificationCodeService {

    public static final int CODE_TTL_MINUTES = 10;
    public static final int RESEND_COOLDOWN_SECONDS = 60;
    public static final int MAX_ATTEMPTS = 5;

    private static final Logger log = LoggerFactory.getLogger(VerificationCodeService.class);

    private final EmailVerificationCodeRepository codeRepository;
    private final PasswordEncoder passwordEncoder;
    private final MailService mailService;
    private final SecureRandom random = new SecureRandom();

    public VerificationCodeService(EmailVerificationCodeRepository codeRepository,
                                   PasswordEncoder passwordEncoder,
                                   MailService mailService) {
        this.codeRepository = codeRepository;
        this.passwordEncoder = passwordEncoder;
        this.mailService = mailService;
    }

    /**
     * Tạo mã mới (thay mã cũ nếu có) và gửi email ngay. Gửi thất bại thì xóa mã vừa tạo
     * (không tính thời gian chờ) và báo lỗi để người dùng thử lại.
     *
     * @param pendingPasswordHash chỉ dùng cho CHANGE_PASSWORD: mật khẩu mới đã băm, áp dụng khi nhập đúng mã
     */
    public CodeSentResponse sendCode(User user, String purpose, String pendingPasswordHash) throws Exception {
        LocalDateTime now = LocalDateTime.now();
        EmailVerificationCode record = codeRepository.findByUserIdAndPurpose(user.getId(), purpose)
                .orElseGet(EmailVerificationCode::new);

        long wait = secondsUntilResend(record, now);
        if (wait > 0) {
            throw new Exception("Mã xác nhận vừa được gửi. Vui lòng đợi " + wait + " giây rồi gửi lại.");
        }

        String code = String.format("%06d", random.nextInt(1_000_000));
        record.setUserId(user.getId());
        record.setPurpose(purpose);
        record.setCodeHash(passwordEncoder.encode(code));
        record.setPendingPasswordHash(pendingPasswordHash);
        record.setAttempts(0);
        record.setSentAt(now);
        record.setExpiresAt(now.plusMinutes(CODE_TTL_MINUTES));
        record = codeRepository.save(record);

        try {
            mailService.sendVerificationCode(new MailService.VerificationCodeMail(
                    user.getEmail(), user.getFullName(), code,
                    EmailVerificationCode.CHANGE_PASSWORD.equals(purpose), CODE_TTL_MINUTES));
        } catch (Exception e) {
            log.error("Không gửi được email mã xác nhận {} (user id {}): {}", purpose, user.getId(), e.getMessage());
            codeRepository.delete(record);
            throw new Exception("Không gửi được email xác nhận. Vui lòng kiểm tra địa chỉ email hoặc thử lại sau ít phút.");
        }

        return new CodeSentResponse("Đã gửi mã xác nhận tới " + user.getEmail() + ".",
                user.getEmail(), CODE_TTL_MINUTES, RESEND_COOLDOWN_SECONDS);
    }

    /** Mã đang chờ xác nhận (nếu có), vd. để gửi lại mã đổi mật khẩu với cùng mật khẩu mới. */
    public EmailVerificationCode findPending(Long userId, String purpose) {
        return codeRepository.findByUserIdAndPurpose(userId, purpose).orElse(null);
    }

    /**
     * Kiểm tra mã. Đúng thì xóa mã (chỉ dùng được một lần) và trả về bản ghi để lấy dữ liệu chờ
     * (vd. mật khẩu mới). Sai thì tăng số lần sai rồi báo lỗi.
     */
    public EmailVerificationCode consume(Long userId, String purpose, String rawCode) throws Exception {
        String code = rawCode == null ? "" : rawCode.replaceAll("\\s+", "");
        if (!code.matches("\\d{6}")) {
            throw new Exception("Mã xác nhận gồm 6 chữ số.");
        }

        EmailVerificationCode record = codeRepository.findByUserIdAndPurpose(userId, purpose)
                .orElseThrow(() -> new Exception("Không có mã xác nhận nào đang chờ. Vui lòng gửi mã mới."));

        if (record.getExpiresAt().isBefore(LocalDateTime.now())) {
            throw new Exception("Mã xác nhận đã hết hạn. Vui lòng gửi mã mới.");
        }
        if (record.getAttempts() >= MAX_ATTEMPTS) {
            throw new Exception("Bạn đã nhập sai quá nhiều lần. Vui lòng gửi mã mới.");
        }
        if (!passwordEncoder.matches(code, record.getCodeHash())) {
            record.setAttempts(record.getAttempts() + 1);
            codeRepository.save(record);
            int left = MAX_ATTEMPTS - record.getAttempts();
            throw new Exception(left > 0
                    ? "Mã xác nhận không đúng. Bạn còn " + left + " lần thử."
                    : "Bạn đã nhập sai quá nhiều lần. Vui lòng gửi mã mới.");
        }

        codeRepository.delete(record);
        return record;
    }

    private static long secondsUntilResend(EmailVerificationCode record, LocalDateTime now) {
        if (record.getSentAt() == null) return 0;
        long elapsed = Duration.between(record.getSentAt(), now).getSeconds();
        return Math.max(0, RESEND_COOLDOWN_SECONDS - elapsed);
    }
}
