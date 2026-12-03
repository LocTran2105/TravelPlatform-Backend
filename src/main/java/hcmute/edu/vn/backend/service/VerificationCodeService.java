package hcmute.edu.vn.backend.service;

import hcmute.edu.vn.backend.dto.EmailVerificationDtos.CodeDeliveryResponse;
import hcmute.edu.vn.backend.dto.EmailVerificationDtos.CodeSentResponse;
import hcmute.edu.vn.backend.entity.EmailVerificationCode;
import hcmute.edu.vn.backend.entity.User;
import hcmute.edu.vn.backend.repository.EmailVerificationCodeRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

/**
 * Mã xác nhận 6 số gửi qua email, dùng chung cho đăng ký và đổi mật khẩu.
 * - Hết hạn sau {@value #CODE_TTL_MINUTES} phút, gửi lại cách nhau tối thiểu {@value #RESEND_COOLDOWN_SECONDS} giây.
 * - Sai {@value #MAX_ATTEMPTS} lần thì mã bị vô hiệu, phải gửi mã mới.
 * - Chỉ lưu BCrypt của mã; mã gốc chỉ có trong email.
 * - Email gửi ở luồng riêng (SMTP mất vài giây) nên API trả lời ngay; kết quả gửi xem qua deliveryStatus.
 *
 * Lưu ý giao dịch: các lỗi ở đây là checked Exception nên nếu hàm gọi có @Transactional (mặc định)
 * thì số lần nhập sai vẫn được lưu lại trước khi báo lỗi.
 */
@Service
public class VerificationCodeService {

    public static final int CODE_TTL_MINUTES = 10;
    public static final int RESEND_COOLDOWN_SECONDS = 60;
    public static final int MAX_ATTEMPTS = 5;

    private static final String SENDING = "SENDING";
    private static final String SENT = "SENT";
    private static final String FAILED = "FAILED";
    private static final String UNKNOWN = "UNKNOWN";

    private static final Logger log = LoggerFactory.getLogger(VerificationCodeService.class);

    private final EmailVerificationCodeRepository codeRepository;
    private final PasswordEncoder passwordEncoder;
    private final MailService mailService;
    private final Executor mailExecutor;
    private final SecureRandom random = new SecureRandom();

    /** Kết quả gửi theo deliveryId; chỉ cần trong lúc người dùng đang chờ nên giữ trong bộ nhớ. */
    private final Map<String, Delivery> deliveries = new ConcurrentHashMap<>();

    private record Delivery(String status, String email, LocalDateTime createdAt) {}

    @Autowired
    public VerificationCodeService(EmailVerificationCodeRepository codeRepository,
                                   PasswordEncoder passwordEncoder,
                                   MailService mailService) {
        // Luồng riêng, không dùng chung với email mời / thông báo để mã không phải xếp hàng sau chúng
        this(codeRepository, passwordEncoder, mailService, Executors.newFixedThreadPool(4, r -> {
            Thread t = new Thread(r, "otp-mail-sender");
            t.setDaemon(true);
            return t;
        }));
    }

    VerificationCodeService(EmailVerificationCodeRepository codeRepository,
                            PasswordEncoder passwordEncoder,
                            MailService mailService,
                            Executor mailExecutor) {
        this.codeRepository = codeRepository;
        this.passwordEncoder = passwordEncoder;
        this.mailService = mailService;
        this.mailExecutor = mailExecutor;
    }

    /**
     * Tạo mã mới (thay mã cũ nếu có) và gửi email ở luồng nền. Gửi thất bại thì xóa mã vừa tạo
     * (không tính thời gian chờ) và deliveryStatus trả FAILED để giao diện báo người dùng gửi lại.
     * Không gọi trong một giao dịch đang mở: luồng gửi mail phải thấy được mã đã lưu.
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
        String codeHash = record.getCodeHash();
        codeRepository.save(record);

        Long userId = user.getId();
        MailService.VerificationCodeMail mail = new MailService.VerificationCodeMail(
                user.getEmail(), user.getFullName(), code,
                EmailVerificationCode.CHANGE_PASSWORD.equals(purpose), CODE_TTL_MINUTES);
        String deliveryId = UUID.randomUUID().toString();
        deliveries.values().removeIf(d -> d.createdAt().isBefore(now.minusMinutes(CODE_TTL_MINUTES)));
        deliveries.put(deliveryId, new Delivery(SENDING, mail.toEmail(), now));
        mailExecutor.execute(() -> deliver(deliveryId, mail, userId, purpose, codeHash, now));

        return new CodeSentResponse("Đang gửi mã xác nhận tới " + user.getEmail() + ".",
                user.getEmail(), CODE_TTL_MINUTES, RESEND_COOLDOWN_SECONDS, deliveryId);
    }

    /** Email của lần gửi này đã đi chưa (SENDING / SENT / FAILED / UNKNOWN). */
    public CodeDeliveryResponse deliveryStatus(String deliveryId) {
        Delivery delivery = deliveries.get(deliveryId);
        if (delivery == null) return new CodeDeliveryResponse(UNKNOWN, null);
        return new CodeDeliveryResponse(delivery.status(), switch (delivery.status()) {
            case SENT -> "Đã gửi mã xác nhận tới " + delivery.email() + ".";
            case FAILED -> "Không gửi được email xác nhận. Vui lòng kiểm tra địa chỉ email hoặc thử lại sau ít phút.";
            default -> "Đang gửi mã xác nhận tới " + delivery.email() + ".";
        });
    }

    private void deliver(String deliveryId, MailService.VerificationCodeMail mail, Long userId, String purpose,
                         String codeHash, LocalDateTime createdAt) {
        String status = FAILED;
        try {
            sendWithRetry(mail);
            status = SENT;
        } catch (Exception e) {
            log.error("Không gửi được email mã xác nhận {} (user id {}): {}", purpose, userId, e.getMessage());
            try {
                // Chỉ xóa đúng mã của lần gửi này, không đụng mã mới hơn
                codeRepository.findByUserIdAndPurpose(userId, purpose)
                        .filter(current -> codeHash.equals(current.getCodeHash()))
                        .ifPresent(codeRepository::delete);
            } catch (Exception cleanupError) {
                log.error("Không xóa được mã xác nhận gửi lỗi (user id {}): {}", userId, cleanupError.getMessage());
            }
        } finally {
            deliveries.put(deliveryId, new Delivery(status, mail.toEmail(), createdAt));
        }
    }

    /** Mạng chập chờn thì thử lại một lần; sai tài khoản SMTP thì thử lại cũng vô ích. */
    private void sendWithRetry(MailService.VerificationCodeMail mail) throws Exception {
        try {
            mailService.sendVerificationCode(mail);
        } catch (MailAuthenticationException e) {
            throw e;
        } catch (Exception e) {
            log.warn("Gửi email mã xác nhận lỗi, thử lại một lần: {}", e.getMessage());
            mailService.sendVerificationCode(mail);
        }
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
