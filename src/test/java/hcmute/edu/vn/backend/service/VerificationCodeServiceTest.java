package hcmute.edu.vn.backend.service;

import hcmute.edu.vn.backend.dto.EmailVerificationDtos.CodeSentResponse;
import hcmute.edu.vn.backend.entity.EmailVerificationCode;
import hcmute.edu.vn.backend.entity.User;
import hcmute.edu.vn.backend.repository.EmailVerificationCodeRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.MailSendException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class VerificationCodeServiceTest {

    private final AtomicReference<EmailVerificationCode> stored = new AtomicReference<>();
    private EmailVerificationCodeRepository repository;
    private MailService mailService;
    private VerificationCodeService service;
    private User user;

    @BeforeEach
    void setUp() {
        repository = mock(EmailVerificationCodeRepository.class);
        mailService = mock(MailService.class);
        // Kho giả trong bộ nhớ: một mã cho (user, mục đích)
        when(repository.findByUserIdAndPurpose(anyLong(), anyString()))
                .thenAnswer(inv -> Optional.ofNullable(stored.get()));
        when(repository.save(any(EmailVerificationCode.class))).thenAnswer(inv -> {
            stored.set(inv.getArgument(0));
            return inv.getArgument(0);
        });
        doAnswer(inv -> { stored.set(null); return null; }).when(repository).delete(any());

        service = new VerificationCodeService(repository, new BCryptPasswordEncoder(4), mailService, Runnable::run);
        user = new User();
        user.setId(7L);
        user.setEmail("traveler@example.com");
        user.setFullName("Traveler");
    }

    private String sendAndCaptureCode() throws Exception {
        CodeSentResponse response = service.sendCode(user, EmailVerificationCode.REGISTER, null);
        assertEquals("traveler@example.com", response.email());
        ArgumentCaptor<MailService.VerificationCodeMail> mail = ArgumentCaptor.forClass(MailService.VerificationCodeMail.class);
        verify(mailService, atLeastOnce()).sendVerificationCode(mail.capture());
        String code = mail.getValue().code();
        assertTrue(code.matches("\\d{6}"), "mã phải gồm 6 chữ số");
        return code;
    }

    @Test
    void correctCodeIsAcceptedOnlyOnce() throws Exception {
        String code = sendAndCaptureCode();
        assertNotEquals(code, stored.get().getCodeHash(), "chỉ lưu bản băm của mã");

        service.consume(7L, EmailVerificationCode.REGISTER, code);
        assertNull(stored.get(), "mã dùng xong phải bị xóa");

        Exception again = assertThrows(Exception.class, () -> service.consume(7L, EmailVerificationCode.REGISTER, code));
        assertTrue(again.getMessage().contains("Không có mã"));
    }

    @Test
    void wrongCodeCountsAttemptsAndLocksAfterFive() throws Exception {
        String code = sendAndCaptureCode();
        String wrong = code.equals("000000") ? "111111" : "000000";

        for (int i = 1; i <= VerificationCodeService.MAX_ATTEMPTS; i++) {
            Exception e = assertThrows(Exception.class, () -> service.consume(7L, EmailVerificationCode.REGISTER, wrong));
            assertEquals(i, stored.get().getAttempts());
            if (i < VerificationCodeService.MAX_ATTEMPTS) {
                assertTrue(e.getMessage().contains("còn " + (VerificationCodeService.MAX_ATTEMPTS - i) + " lần"));
            }
        }
        // Đã khóa: kể cả mã đúng cũng không dùng được nữa
        Exception locked = assertThrows(Exception.class, () -> service.consume(7L, EmailVerificationCode.REGISTER, code));
        assertTrue(locked.getMessage().contains("quá nhiều lần"));
    }

    @Test
    void expiredCodeIsRejected() throws Exception {
        String code = sendAndCaptureCode();
        stored.get().setExpiresAt(LocalDateTime.now().minusSeconds(1));

        Exception e = assertThrows(Exception.class, () -> service.consume(7L, EmailVerificationCode.REGISTER, code));
        assertTrue(e.getMessage().contains("hết hạn"));
    }

    @Test
    void resendIsBlockedDuringCooldown() throws Exception {
        sendAndCaptureCode();
        Exception e = assertThrows(Exception.class, () -> service.sendCode(user, EmailVerificationCode.REGISTER, null));
        assertTrue(e.getMessage().contains("giây"));

        stored.get().setSentAt(LocalDateTime.now().minusSeconds(VerificationCodeService.RESEND_COOLDOWN_SECONDS + 1));
        assertDoesNotThrow(() -> service.sendCode(user, EmailVerificationCode.REGISTER, null));
    }

    @Test
    void failedMailRemovesCodeSoUserCanRetryImmediately() throws Exception {
        doThrow(new MailSendException("SMTP down")).when(mailService).sendVerificationCode(any());

        CodeSentResponse response = service.sendCode(user, EmailVerificationCode.REGISTER, null);
        var delivery = service.deliveryStatus(response.deliveryId());
        assertEquals("FAILED", delivery.status());
        assertTrue(delivery.message().contains("Không gửi được email"));
        assertNull(stored.get(), "gửi lỗi thì không giữ mã (không bị tính thời gian chờ)");
        verify(mailService, times(2)).sendVerificationCode(any());
    }

    @Test
    void wrongSmtpAccountIsNotRetried() throws Exception {
        doThrow(new MailAuthenticationException("bad login")).when(mailService).sendVerificationCode(any());

        CodeSentResponse response = service.sendCode(user, EmailVerificationCode.REGISTER, null);
        assertEquals("FAILED", service.deliveryStatus(response.deliveryId()).status());
        verify(mailService, times(1)).sendVerificationCode(any());
    }

    @Test
    void temporaryMailErrorIsRetriedOnce() throws Exception {
        doThrow(new MailSendException("timeout")).doNothing().when(mailService).sendVerificationCode(any());

        CodeSentResponse response = service.sendCode(user, EmailVerificationCode.REGISTER, null);
        assertEquals("SENT", service.deliveryStatus(response.deliveryId()).status());
        assertNotNull(stored.get());
    }

    @Test
    void sendCodeReturnsBeforeMailIsSent() throws Exception {
        List<Runnable> queue = new ArrayList<>();
        service = new VerificationCodeService(repository, new BCryptPasswordEncoder(4), mailService, queue::add);

        CodeSentResponse response = service.sendCode(user, EmailVerificationCode.REGISTER, null);
        verify(mailService, never()).sendVerificationCode(any());
        assertEquals("SENDING", service.deliveryStatus(response.deliveryId()).status());

        queue.forEach(Runnable::run);
        assertEquals("SENT", service.deliveryStatus(response.deliveryId()).status());
        assertEquals("UNKNOWN", service.deliveryStatus("khong-co").status());
    }

    @Test
    void lateFailureDoesNotDeleteNewerCode() throws Exception {
        List<Runnable> queue = new ArrayList<>();
        service = new VerificationCodeService(repository, new BCryptPasswordEncoder(4), mailService, queue::add);
        doThrow(new MailSendException("SMTP down")).when(mailService).sendVerificationCode(any());

        service.sendCode(user, EmailVerificationCode.REGISTER, null);
        stored.get().setCodeHash("ma-moi-hon");
        queue.forEach(Runnable::run);
        assertNotNull(stored.get(), "mã mới hơn phải được giữ lại");
    }

    @Test
    void malformedCodeIsRejectedWithoutCountingAttempt() throws Exception {
        sendAndCaptureCode();
        Exception e = assertThrows(Exception.class, () -> service.consume(7L, EmailVerificationCode.REGISTER, "12ab"));
        assertTrue(e.getMessage().contains("6 chữ số"));
        assertEquals(0, stored.get().getAttempts());
    }
}
