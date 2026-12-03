package hcmute.edu.vn.backend.service;

import jakarta.annotation.PreDestroy;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

import java.io.UnsupportedEncodingException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Gửi email của hệ thống. Việc gửi chạy trên luồng riêng nên không làm chậm request,
 * và lỗi gửi mail (Gmail từ chối, mất mạng...) chỉ được ghi log, không làm hỏng
 * thao tác chính (vd: tạo chuyến đi).
 */
@Service
public class MailService {

    private static final Logger log = LoggerFactory.getLogger(MailService.class);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy");

    /** Dữ liệu một email mời. token là token gốc (chỉ tồn tại trong email này). */
    public record TripInvitationMail(
            String toEmail,
            String inviterName,
            String tripTitle,
            String destination,
            LocalDate startDate,
            LocalDate endDate,
            String role,
            String token,
            LocalDateTime expiresAt) {}

    /**
     * Kết quả xét đơn ứng tuyển kiểm duyệt viên.
     *
     * @param note ghi chú của quản trị viên (khi duyệt) hoặc lý do từ chối; có thể null khi duyệt
     */
    public record ModeratorResultMail(
            String toEmail,
            String fullName,
            boolean approved,
            String recruitmentTitle,
            Long recruitmentId,
            String note) {}

    /**
     * Mã xác nhận 6 số gửi qua email.
     *
     * @param changePassword true: xác nhận đổi mật khẩu; false: xác minh email khi đăng ký
     */
    public record VerificationCodeMail(
            String toEmail,
            String fullName,
            String code,
            boolean changePassword,
            int expiresInMinutes) {}

    private final JavaMailSender mailSender;
    private final String fromAddress;
    private final String frontendUrl;

    private final ExecutorService executor = Executors.newFixedThreadPool(2, r -> {
        Thread t = new Thread(r, "mail-sender");
        t.setDaemon(true);
        return t;
    });

    public MailService(JavaMailSender mailSender,
                       @Value("${spring.mail.username:}") String fromAddress,
                       @Value("${app.frontend-url:http://localhost:5173}") String frontendUrl) {
        this.mailSender = mailSender;
        this.fromAddress = fromAddress == null ? "" : fromAddress.trim();
        this.frontendUrl = frontendUrl == null ? "" : frontendUrl.trim();
    }

    @PreDestroy
    void shutdown() {
        executor.shutdown();
    }

    public String buildInviteLink(String token) {
        String base = frontendUrl;
        while (base.endsWith("/")) base = base.substring(0, base.length() - 1);
        return base + "/invite/" + token;
    }

    /** Gửi bất đồng bộ; không ném lỗi ra ngoài. */
    public void sendTripInvitation(TripInvitationMail mail) {
        executor.execute(() -> {
            try {
                send(mail);
            } catch (Exception e) {
                log.error("Không gửi được email mời tham gia chuyến đi (người nhận: {}): {}",
                        maskForLog(mail.toEmail()), e.getMessage());
            }
        });
    }

    private void send(TripInvitationMail mail) throws MessagingException, UnsupportedEncodingException {
        String link = buildInviteLink(mail.token());

        MimeMessage message = mailSender.createMimeMessage();
        MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
        if (!fromAddress.isEmpty()) {
            helper.setFrom(fromAddress, "TravelPlatform");
        }
        helper.setTo(mail.toEmail());
        helper.setSubject(buildSubject(mail));
        helper.setText(buildPlainText(mail, link), buildHtml(mail, link));
        mailSender.send(message);
    }

    /** Gửi bất đồng bộ email kết quả ứng tuyển kiểm duyệt viên; không ném lỗi ra ngoài. */
    public void sendModeratorApplicationResult(ModeratorResultMail mail) {
        if (mail == null || !notBlank(mail.toEmail())) return;
        executor.execute(() -> {
            try {
                String link = buildLink(mail.approved()
                        ? "/moderation"
                        : mail.recruitmentId() == null
                                ? "/tuyen-kiem-duyet-vien"
                                : "/tuyen-kiem-duyet-vien/" + mail.recruitmentId());
                MimeMessage message = mailSender.createMimeMessage();
                MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
                if (!fromAddress.isEmpty()) {
                    helper.setFrom(fromAddress, "TravelPlatform");
                }
                helper.setTo(mail.toEmail());
                helper.setSubject(buildResultSubject(mail));
                helper.setText(buildResultPlainText(mail, link), buildResultHtml(mail, link));
                mailSender.send(message);
            } catch (Exception e) {
                log.error("Không gửi được email kết quả ứng tuyển kiểm duyệt viên (người nhận: {}): {}",
                        maskForLog(mail.toEmail()), e.getMessage());
            }
        });
    }

    /**
     * Gửi mã xác nhận trên luồng đang gọi và ném lỗi nếu thất bại. VerificationCodeService gọi hàm này
     * từ luồng riêng và ghi lại kết quả để báo cho người dùng.
     */
    public void sendVerificationCode(VerificationCodeMail mail) throws MessagingException, UnsupportedEncodingException {
        MimeMessage message = mailSender.createMimeMessage();
        MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
        if (!fromAddress.isEmpty()) {
            helper.setFrom(fromAddress, "TravelPlatform");
        }
        helper.setTo(mail.toEmail());
        helper.setSubject(buildCodeSubject(mail));
        helper.setText(buildCodePlainText(mail), buildCodeHtml(mail));
        mailSender.send(message);
    }

    /** Gửi bất đồng bộ email báo mật khẩu vừa được đổi; không ném lỗi ra ngoài. */
    public void sendPasswordChangedNotice(String toEmail, String fullName) {
        if (!notBlank(toEmail)) return;
        LocalDateTime changedAt = LocalDateTime.now();
        executor.execute(() -> {
            try {
                String link = buildLink("/login");
                MimeMessage message = mailSender.createMimeMessage();
                MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
                if (!fromAddress.isEmpty()) {
                    helper.setFrom(fromAddress, "TravelPlatform");
                }
                helper.setTo(toEmail);
                helper.setSubject("Mật khẩu TravelPlatform của bạn vừa được thay đổi");
                helper.setText(buildPasswordChangedPlainText(fullName, changedAt, link),
                        buildPasswordChangedHtml(fullName, changedAt, link));
                mailSender.send(message);
            } catch (Exception e) {
                log.error("Không gửi được email báo đổi mật khẩu (người nhận: {}): {}",
                        maskForLog(toEmail), e.getMessage());
            }
        });
    }

    /** Gửi bất đồng bộ email báo tài khoản bị khóa / được mở khóa; không ném lỗi ra ngoài. */
    public void sendAccountStatusNotice(String toEmail, String fullName, boolean locked, String reason) {
        if (!notBlank(toEmail)) return;
        executor.execute(() -> {
            try {
                String link = buildLink("/login");
                MimeMessage message = mailSender.createMimeMessage();
                MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
                if (!fromAddress.isEmpty()) {
                    helper.setFrom(fromAddress, "TravelPlatform");
                }
                helper.setTo(toEmail);
                helper.setSubject(locked
                        ? "Tài khoản TravelPlatform của bạn đã bị tạm khóa"
                        : "Tài khoản TravelPlatform của bạn đã được mở khóa");
                helper.setText(buildAccountStatusPlainText(fullName, locked, reason, link),
                        buildAccountStatusHtml(fullName, locked, reason, link));
                mailSender.send(message);
            } catch (Exception e) {
                log.error("Không gửi được email báo trạng thái tài khoản (người nhận: {}): {}",
                        maskForLog(toEmail), e.getMessage());
            }
        });
    }

    static String buildAccountStatusPlainText(String fullName, boolean locked, String reason, String link) {
        String name = notBlank(fullName) ? clean(fullName) : "bạn";
        if (locked) {
            return "Chào " + name + ",\n\n"
                    + "Tài khoản TravelPlatform của bạn đã bị quản trị viên tạm khóa.\n"
                    + "Lý do: " + (notBlank(reason) ? clean(reason) : "vi phạm quy định cộng đồng") + "\n\n"
                    + "Trong thời gian bị khóa, bạn không thể đăng nhập. Nếu cho rằng đây là nhầm lẫn, "
                    + "hãy trả lời email này để được xem xét lại.\n\n"
                    + "TravelPlatform";
        }
        return "Chào " + name + ",\n\n"
                + "Tài khoản TravelPlatform của bạn đã được mở khóa. Bạn có thể đăng nhập lại:\n"
                + link + "\n\n"
                + "TravelPlatform";
    }

    static String buildAccountStatusHtml(String fullName, boolean locked, String reason, String link) {
        String name = esc(notBlank(fullName) ? clean(fullName) : "bạn");
        if (locked) {
            String body = "<p style=\"margin:0 0 18px;font-size:15px;line-height:1.6;color:#475569;\">Chào <strong style=\"color:#0f172a;\">"
                    + name + "</strong>, tài khoản TravelPlatform của bạn đã bị quản trị viên tạm khóa.</p>"
                    + infoBox("Lý do", esc(notBlank(reason) ? clean(reason) : "Vi phạm quy định cộng đồng"), "#fef2f2", "#fecaca");
            return emailLayout("Tài khoản đã bị tạm khóa", "#b91c1c", body,
                    "Trong thời gian bị khóa, bạn không thể đăng nhập. Nếu cho rằng đây là nhầm lẫn, hãy trả lời email này để được xem xét lại.");
        }
        String body = "<p style=\"margin:0 0 18px;font-size:15px;line-height:1.6;color:#475569;\">Chào <strong style=\"color:#0f172a;\">"
                + name + "</strong>, tài khoản TravelPlatform của bạn đã được mở khóa.</p>"
                + "<table role=\"presentation\" cellpadding=\"0\" cellspacing=\"0\" style=\"margin:0 auto 22px;\"><tr><td style=\"background:#FF5645;border-radius:999px;\">"
                + "<a href=\"" + esc(link) + "\" style=\"display:inline-block;padding:13px 34px;font-size:15px;font-weight:700;color:#ffffff;text-decoration:none;\">Đăng nhập</a>"
                + "</td></tr></table>";
        return emailLayout("Tài khoản đã được mở khóa", "#0f172a", body,
                "Email này được gửi tự động khi trạng thái tài khoản của bạn thay đổi.");
    }

    /** Ghép đường dẫn frontend: buildLink("/moderation") -> "http://localhost:5173/moderation". */
    String buildLink(String path) {
        String base = frontendUrl;
        while (base.endsWith("/")) base = base.substring(0, base.length() - 1);
        return base + path;
    }

    // ------------------------------------------------------------------
    // Email mã xác nhận (đăng ký / đổi mật khẩu) và báo đổi mật khẩu
    // ------------------------------------------------------------------

    static String buildCodeSubject(VerificationCodeMail m) {
        return m.changePassword()
                ? m.code() + " là mã xác nhận đổi mật khẩu TravelPlatform"
                : m.code() + " là mã xác minh email TravelPlatform của bạn";
    }

    static String buildCodePlainText(VerificationCodeMail m) {
        String name = notBlank(m.fullName()) ? clean(m.fullName()) : "bạn";
        StringBuilder sb = new StringBuilder();
        sb.append("Chào ").append(name).append(",\n\n");
        sb.append(m.changePassword()
                ? "Bạn vừa yêu cầu đổi mật khẩu tài khoản TravelPlatform. Nhập mã sau để xác nhận:\n\n"
                : "Cảm ơn bạn đã đăng ký TravelPlatform. Nhập mã sau để xác minh email và kích hoạt tài khoản:\n\n");
        sb.append("    ").append(m.code()).append("\n\n");
        sb.append("Mã có hiệu lực trong ").append(m.expiresInMinutes()).append(" phút và chỉ dùng được một lần. ")
                .append("Không chia sẻ mã này cho bất kỳ ai, kể cả người tự nhận là nhân viên TravelPlatform.\n\n");
        sb.append(m.changePassword()
                ? "Nếu bạn không yêu cầu đổi mật khẩu, hãy bỏ qua email này: mật khẩu sẽ không thay đổi. "
                        + "Có người đã biết mật khẩu hiện tại của bạn, nên hãy đổi mật khẩu càng sớm càng tốt.\n\n"
                : "Nếu bạn không đăng ký tài khoản, hãy bỏ qua email này.\n\n");
        sb.append("TravelPlatform");
        return sb.toString();
    }

    static String buildCodeHtml(VerificationCodeMail m) {
        String name = esc(notBlank(m.fullName()) ? clean(m.fullName()) : "bạn");
        String heading = m.changePassword() ? "Xác nhận đổi mật khẩu" : "Xác minh địa chỉ email";
        String intro = m.changePassword()
                ? "Chào <strong style=\"color:#0f172a;\">" + name + "</strong>, bạn vừa yêu cầu đổi mật khẩu tài khoản TravelPlatform. Nhập mã dưới đây để xác nhận."
                : "Chào <strong style=\"color:#0f172a;\">" + name + "</strong>, cảm ơn bạn đã đăng ký TravelPlatform. Nhập mã dưới đây để xác minh email và kích hoạt tài khoản.";
        String footer = m.changePassword()
                ? "Nếu bạn không yêu cầu đổi mật khẩu, hãy bỏ qua email này: mật khẩu sẽ không thay đổi. "
                        + "Có người đã biết mật khẩu hiện tại của bạn, nên hãy đổi mật khẩu càng sớm càng tốt."
                : "Nếu bạn không đăng ký tài khoản TravelPlatform, hãy bỏ qua email này.";

        String body = "<p style=\"margin:0 0 20px;font-size:15px;line-height:1.6;color:#475569;\">" + intro + "</p>"
                + "<table role=\"presentation\" cellpadding=\"0\" cellspacing=\"0\" style=\"margin:0 auto 18px;\"><tr>"
                + "<td style=\"background:#fff5f3;border:1px dashed #ffb4a8;border-radius:14px;padding:16px 30px;"
                + "font-family:Consolas,Menlo,monospace;font-size:32px;font-weight:800;letter-spacing:10px;color:#0f172a;\">"
                + esc(m.code()) + "</td></tr></table>"
                + "<p style=\"margin:0 0 20px;font-size:13px;line-height:1.6;color:#64748b;text-align:center;\">"
                + "Mã có hiệu lực trong <strong>" + m.expiresInMinutes() + " phút</strong> và chỉ dùng được một lần.<br>"
                + "Không chia sẻ mã này cho bất kỳ ai, kể cả người tự nhận là nhân viên TravelPlatform.</p>";
        return emailLayout(heading, "#0f172a", body, footer);
    }

    static String buildPasswordChangedPlainText(String fullName, LocalDateTime changedAt, String link) {
        String name = notBlank(fullName) ? clean(fullName) : "bạn";
        return "Chào " + name + ",\n\n"
                + "Mật khẩu tài khoản TravelPlatform của bạn đã được thay đổi lúc " + changedAt.format(DATE_TIME) + ".\n\n"
                + "Nếu đó là bạn, bạn không cần làm gì thêm.\n"
                + "Nếu không phải bạn, hãy dùng chức năng \"Quên mật khẩu\" ở trang đăng nhập để lấy lại tài khoản ngay:\n"
                + link + "\n\n"
                + "TravelPlatform";
    }

    static String buildPasswordChangedHtml(String fullName, LocalDateTime changedAt, String link) {
        String name = esc(notBlank(fullName) ? clean(fullName) : "bạn");
        String href = esc(link);
        String body = "<p style=\"margin:0 0 18px;font-size:15px;line-height:1.6;color:#475569;\">Chào <strong style=\"color:#0f172a;\">"
                + name + "</strong>, mật khẩu tài khoản TravelPlatform của bạn đã được thay đổi lúc <strong style=\"color:#0f172a;\">"
                + esc(changedAt.format(DATE_TIME)) + "</strong>.</p>"
                + infoBox("Không phải bạn?", "Hãy dùng chức năng <strong>Quên mật khẩu</strong> ở trang đăng nhập để đặt lại mật khẩu ngay.",
                        "#fef2f2", "#fecaca")
                + "<table role=\"presentation\" cellpadding=\"0\" cellspacing=\"0\" style=\"margin:0 auto 22px;\"><tr><td style=\"background:#FF5645;border-radius:999px;\">"
                + "<a href=\"" + href + "\" style=\"display:inline-block;padding:13px 34px;font-size:15px;font-weight:700;color:#ffffff;text-decoration:none;\">Đến trang đăng nhập</a>"
                + "</td></tr></table>";
        return emailLayout("Mật khẩu đã được thay đổi", "#0f172a", body,
                "Nếu đó là bạn, bạn không cần làm gì thêm. Email này được gửi tự động để bảo vệ tài khoản của bạn.");
    }

    /** Khung chung (logo, tiêu đề, nội dung, chân email). bodyHtml phải đã được escape; heading/footer là chữ thường. */
    private static String emailLayout(String heading, String headingColor, String bodyHtml, String footer) {
        return "<!DOCTYPE html><html lang=\"vi\"><head><meta charset=\"UTF-8\">"
                + "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"></head>"
                + "<body style=\"margin:0;padding:0;background:#f1f5f9;font-family:Segoe UI,Arial,sans-serif;\">"
                + "<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" style=\"background:#f1f5f9;padding:32px 12px;\"><tr><td align=\"center\">"
                + "<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" style=\"max-width:520px;background:#ffffff;border-radius:16px;overflow:hidden;\">"
                + "<tr><td style=\"padding:22px 32px;border-bottom:1px solid #f1f5f9;font-size:18px;font-weight:800;color:#0f172a;\">"
                + "<span style=\"color:#FF5645;\">&#9679;</span> TravelPlatform</td></tr>"
                + "<tr><td style=\"padding:28px 32px 8px;\">"
                + "<h1 style=\"margin:0 0 10px;font-size:22px;line-height:1.3;color:" + headingColor + ";\">" + esc(heading) + "</h1>"
                + bodyHtml
                + "</td></tr>"
                + "<tr><td style=\"padding:16px 32px 24px;font-size:12px;line-height:1.6;color:#94a3b8;border-top:1px solid #f1f5f9;\">" + esc(footer) + "</td></tr>"
                + "</table></td></tr></table></body></html>";
    }

    // ------------------------------------------------------------------
    // Email kết quả ứng tuyển kiểm duyệt viên
    // ------------------------------------------------------------------

    static String buildResultSubject(ModeratorResultMail m) {
        return m.approved()
                ? "Chúc mừng! Bạn đã trở thành kiểm duyệt viên TravelPlatform"
                : "Kết quả ứng tuyển kiểm duyệt viên TravelPlatform";
    }

    static String buildResultPlainText(ModeratorResultMail m, String link) {
        String name = notBlank(m.fullName()) ? clean(m.fullName()) : "bạn";
        String title = clean(m.recruitmentTitle());
        StringBuilder sb = new StringBuilder();
        sb.append("Chào ").append(name).append(",\n\n");
        if (m.approved()) {
            sb.append("Đơn ứng tuyển kiểm duyệt viên của bạn");
            if (!title.isEmpty()) sb.append(" (đợt tuyển \"").append(title).append("\")");
            sb.append(" đã được duyệt. Tài khoản của bạn đã được cấp quyền kiểm duyệt.\n\n");
            sb.append("Kiểm duyệt viên xem xét các báo cáo vi phạm và ẩn hoặc khôi phục bài viết, bình luận, ")
                    .append("đánh giá địa điểm không phù hợp.\n\n");
            if (notBlank(m.note())) sb.append("Ghi chú từ quản trị viên: ").append(m.note().trim()).append("\n\n");
            sb.append("Vào Khu kiểm duyệt (tải lại trang hoặc đăng nhập lại nếu chưa thấy):\n").append(link).append("\n\n");
        } else {
            sb.append("Cảm ơn bạn đã ứng tuyển kiểm duyệt viên");
            if (!title.isEmpty()) sb.append(" trong đợt tuyển \"").append(title).append("\"");
            sb.append(". Rất tiếc, đơn của bạn lần này chưa được chấp nhận.\n\n");
            if (notBlank(m.note())) sb.append("Lý do: ").append(m.note().trim()).append("\n\n");
            sb.append("Bạn có thể ứng tuyển ở các đợt tuyển sau. Xem đợt tuyển:\n").append(link).append("\n\n");
        }
        sb.append("TravelPlatform");
        return sb.toString();
    }

    static String buildResultHtml(ModeratorResultMail m, String link) {
        String name = esc(notBlank(m.fullName()) ? clean(m.fullName()) : "bạn");
        String title = esc(clean(m.recruitmentTitle()));
        String href = esc(link);
        // Ghi chú / lý do có thể nhiều dòng: escape trước rồi mới đổi xuống dòng thành <br>.
        String note = notBlank(m.note())
                ? esc(m.note().trim()).replace("\r\n", "\n").replace("\n", "<br>")
                : "";
        String round = title.isEmpty() ? "" : " trong đợt tuyển <strong style=\"color:#0f172a;\">" + title + "</strong>";

        String accent;
        String heading;
        String intro;
        String noteBlock = "";
        String button;
        String footer;
        if (m.approved()) {
            accent = "#059669";
            heading = "Chúc mừng, bạn đã trở thành kiểm duyệt viên";
            intro = "Chào <strong style=\"color:#0f172a;\">" + name + "</strong>, đơn ứng tuyển kiểm duyệt viên của bạn"
                    + round + " đã được duyệt. Tài khoản của bạn đã được cấp quyền kiểm duyệt.";
            if (!note.isEmpty()) noteBlock = infoBox("Ghi chú từ quản trị viên", note, "#f0fdf4", "#bbf7d0");
            button = "Vào Khu kiểm duyệt";
            footer = "Kiểm duyệt viên xem xét các báo cáo vi phạm và ẩn hoặc khôi phục bài viết, bình luận, đánh giá địa điểm "
                    + "không phù hợp. Nếu chưa thấy Khu kiểm duyệt, hãy tải lại trang hoặc đăng nhập lại.";
        } else {
            accent = "#FF5645";
            heading = "Kết quả ứng tuyển kiểm duyệt viên";
            intro = "Chào <strong style=\"color:#0f172a;\">" + name + "</strong>, cảm ơn bạn đã ứng tuyển kiểm duyệt viên"
                    + round + ". Rất tiếc, đơn của bạn lần này chưa được chấp nhận.";
            if (!note.isEmpty()) noteBlock = infoBox("Lý do", note, "#fef2f2", "#fecaca");
            button = "Xem đợt tuyển";
            footer = "Bạn có thể ứng tuyển ở các đợt tuyển sau. Cảm ơn bạn đã chung tay xây dựng cộng đồng TravelPlatform.";
        }

        return "<!DOCTYPE html><html lang=\"vi\"><head><meta charset=\"UTF-8\">"
                + "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"></head>"
                + "<body style=\"margin:0;padding:0;background:#f1f5f9;font-family:Segoe UI,Arial,sans-serif;\">"
                + "<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" style=\"background:#f1f5f9;padding:32px 12px;\"><tr><td align=\"center\">"
                + "<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" style=\"max-width:520px;background:#ffffff;border-radius:16px;overflow:hidden;\">"
                + "<tr><td style=\"padding:22px 32px;border-bottom:1px solid #f1f5f9;font-size:18px;font-weight:800;color:#0f172a;\">"
                + "<span style=\"color:#FF5645;\">&#9679;</span> TravelPlatform</td></tr>"
                + "<tr><td style=\"padding:28px 32px 8px;\">"
                + "<h1 style=\"margin:0 0 10px;font-size:22px;line-height:1.3;color:" + accent + ";\">" + heading + "</h1>"
                + "<p style=\"margin:0 0 18px;font-size:15px;line-height:1.6;color:#475569;\">" + intro + "</p>"
                + noteBlock
                + "<table role=\"presentation\" cellpadding=\"0\" cellspacing=\"0\" style=\"margin:0 auto 22px;\"><tr><td style=\"background:#FF5645;border-radius:999px;\">"
                + "<a href=\"" + href + "\" style=\"display:inline-block;padding:13px 34px;font-size:15px;font-weight:700;color:#ffffff;text-decoration:none;\">" + button + "</a>"
                + "</td></tr></table>"
                + "<p style=\"margin:0 0 20px;font-size:13px;line-height:1.6;color:#64748b;\">Nút không bấm được? Dán liên kết này vào trình duyệt:<br>"
                + "<a href=\"" + href + "\" style=\"color:#FF5645;word-break:break-all;\">" + href + "</a></p>"
                + "</td></tr>"
                + "<tr><td style=\"padding:16px 32px 24px;font-size:12px;line-height:1.6;color:#94a3b8;border-top:1px solid #f1f5f9;\">" + footer + "</td></tr>"
                + "</table></td></tr></table></body></html>";
    }

    /** Khung ghi chú (label và html phải đã được escape). */
    private static String infoBox(String label, String html, String bg, String border) {
        return "<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" style=\"background:" + bg
                + ";border:1px solid " + border + ";border-radius:12px;margin-bottom:24px;\"><tr><td style=\"padding:12px 16px;\">"
                + "<div style=\"font-size:12px;font-weight:700;color:#64748b;margin-bottom:4px;\">" + label + "</div>"
                + "<div style=\"font-size:14px;line-height:1.6;color:#0f172a;\">" + html + "</div>"
                + "</td></tr></table>";
    }

    // ------------------------------------------------------------------
    // Nội dung email (static + package-private để kiểm thử độc lập)
    // ------------------------------------------------------------------

    static String buildSubject(TripInvitationMail m) {
        String s = clean(m.inviterName()) + " mời bạn tham gia chuyến đi " + clean(m.tripTitle());
        return s.length() > 150 ? s.substring(0, 147) + "..." : s;
    }

    static String buildPlainText(TripInvitationMail m, String link) {
        StringBuilder sb = new StringBuilder();
        sb.append(clean(m.inviterName())).append(" mời bạn tham gia chuyến đi \"")
                .append(clean(m.tripTitle())).append("\" trên TravelPlatform.\n\n");
        if (notBlank(m.destination())) sb.append("Điểm đến: ").append(clean(m.destination())).append('\n');
        String dates = dateRange(m.startDate(), m.endDate());
        if (!dates.isEmpty()) sb.append("Thời gian: ").append(dates).append('\n');
        sb.append("Quyền của bạn: ").append(roleText(m.role())).append("\n\n");
        sb.append("Mở liên kết để xem lời mời và bấm Tham gia:\n").append(link).append("\n\n");
        if (m.expiresAt() != null) {
            sb.append("Lời mời có hiệu lực đến ").append(m.expiresAt().format(DATE_TIME)).append(".\n");
        }
        sb.append("Nếu bạn chưa có tài khoản, hãy đăng ký bằng chính địa chỉ email này.\n");
        sb.append("Nếu bạn không quen người mời, hãy bỏ qua email này.");
        return sb.toString();
    }

    static String buildHtml(TripInvitationMail m, String link) {
        String inviter = esc(clean(m.inviterName()));
        String title = esc(clean(m.tripTitle()));
        String href = esc(link);

        StringBuilder rows = new StringBuilder();
        if (notBlank(m.destination())) {
            rows.append(row("Điểm đến", esc(clean(m.destination()))));
        }
        String dates = dateRange(m.startDate(), m.endDate());
        if (!dates.isEmpty()) {
            rows.append(row("Thời gian", esc(dates)));
        }
        rows.append(row("Quyền của bạn", esc(roleText(m.role()))));

        String expiry = m.expiresAt() == null ? "" :
                "<p style=\"margin:0 0 6px;font-size:13px;color:#64748b;\">Lời mời có hiệu lực đến "
                        + esc(m.expiresAt().format(DATE_TIME)) + ".</p>";

        return "<!DOCTYPE html><html lang=\"vi\"><head><meta charset=\"UTF-8\">"
                + "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"></head>"
                + "<body style=\"margin:0;padding:0;background:#f1f5f9;font-family:Segoe UI,Arial,sans-serif;\">"
                + "<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" style=\"background:#f1f5f9;padding:32px 12px;\"><tr><td align=\"center\">"
                + "<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" style=\"max-width:520px;background:#ffffff;border-radius:16px;overflow:hidden;\">"
                + "<tr><td style=\"padding:22px 32px;border-bottom:1px solid #f1f5f9;font-size:18px;font-weight:800;color:#0f172a;\">"
                + "<span style=\"color:#FF5645;\">&#9679;</span> TravelPlatform</td></tr>"
                + "<tr><td style=\"padding:28px 32px 8px;\">"
                + "<h1 style=\"margin:0 0 10px;font-size:22px;line-height:1.3;color:#0f172a;\">" + inviter + " mời bạn cùng lên kế hoạch chuyến đi</h1>"
                + "<p style=\"margin:0 0 18px;font-size:15px;line-height:1.6;color:#475569;\">Bạn được mời tham gia chuyến đi <strong style=\"color:#0f172a;\">" + title + "</strong>.</p>"
                + "<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" style=\"background:#f8fafc;border:1px solid #e2e8f0;border-radius:12px;padding:6px 16px;margin-bottom:24px;\">"
                + rows + "</table>"
                + "<table role=\"presentation\" cellpadding=\"0\" cellspacing=\"0\" style=\"margin:0 auto 22px;\"><tr><td style=\"background:#FF5645;border-radius:999px;\">"
                + "<a href=\"" + href + "\" style=\"display:inline-block;padding:13px 34px;font-size:15px;font-weight:700;color:#ffffff;text-decoration:none;\">Xem lời mời</a>"
                + "</td></tr></table>"
                + expiry
                + "<p style=\"margin:0 0 6px;font-size:13px;line-height:1.6;color:#64748b;\">Nếu bạn chưa có tài khoản, hãy đăng ký bằng chính địa chỉ email này rồi bấm <strong>Tham gia</strong>.</p>"
                + "<p style=\"margin:0 0 20px;font-size:13px;line-height:1.6;color:#64748b;\">Nút không bấm được? Dán liên kết này vào trình duyệt:<br>"
                + "<a href=\"" + href + "\" style=\"color:#FF5645;word-break:break-all;\">" + href + "</a></p>"
                + "</td></tr>"
                + "<tr><td style=\"padding:16px 32px 24px;font-size:12px;color:#94a3b8;border-top:1px solid #f1f5f9;\">Nếu bạn không quen người mời, hãy bỏ qua email này. Bạn sẽ không bị thêm vào chuyến đi nếu không bấm Tham gia.</td></tr>"
                + "</table></td></tr></table></body></html>";
    }

    private static String row(String label, String value) {
        return "<tr><td style=\"padding:9px 0;font-size:13px;color:#64748b;width:120px;vertical-align:top;\">" + label + "</td>"
                + "<td style=\"padding:9px 0;font-size:14px;font-weight:600;color:#0f172a;\">" + value + "</td></tr>";
    }

    private static String roleText(String role) {
        return "VIEWER".equalsIgnoreCase(role) ? "Chỉ xem" : "Xem và chỉnh sửa";
    }

    private static String dateRange(LocalDate start, LocalDate end) {
        if (start == null) return "";
        if (end == null || end.equals(start)) return start.format(DATE);
        return start.format(DATE) + " - " + end.format(DATE);
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }

    /** Bỏ xuống dòng/ký tự điều khiển (chống chèn header trong subject). */
    private static String clean(String s) {
        if (s == null) return "";
        return s.replaceAll("[\\p{Cntrl}]+", " ").trim();
    }

    static String esc(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder(s.length() + 16);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '&': sb.append("&amp;"); break;
                case '<': sb.append("&lt;"); break;
                case '>': sb.append("&gt;"); break;
                case '"': sb.append("&quot;"); break;
                case '\'': sb.append("&#39;"); break;
                default: sb.append(c);
            }
        }
        return sb.toString();
    }

    private static String maskForLog(String email) {
        if (email == null) return "";
        int at = email.indexOf('@');
        return at <= 1 ? "***" + (at < 0 ? "" : email.substring(at)) : email.charAt(0) + "***" + email.substring(at);
    }
}
