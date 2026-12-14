package hcmute.edu.vn.backend.MOD;

import hcmute.edu.vn.backend.dto.ModerationDto.ReportInfo;
import hcmute.edu.vn.backend.dto.ModerationDto.ReportRequest;
import hcmute.edu.vn.backend.dto.ModerationDto.TargetDetail;
import hcmute.edu.vn.backend.dto.SignupRequest;
import hcmute.edu.vn.backend.entity.Post;
import hcmute.edu.vn.backend.entity.User;
import hcmute.edu.vn.backend.repository.PostRepository;
import hcmute.edu.vn.backend.repository.UserRepository;
import hcmute.edu.vn.backend.service.AuthService;
import hcmute.edu.vn.backend.service.ModerationService;
import hcmute.edu.vn.backend.service.PostAccessService;
import hcmute.edu.vn.backend.service.ReportService;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

/**
 * Mô-đun MOD – kiểm thử tích hợp với CSDL MySQL riêng (travelplatform_test).
 * TC-MOD-035: bài PUBLIC có 2 báo cáo; kiểm duyệt viên ẩn → báo cáo RESOLVED/HIDDEN, 1 dòng HIDE report_count = 2,
 * người khác không còn xem được bài (bảng báo cáo thực tế tên là {@code reports}).
 */
@SpringBootTest
@ActiveProfiles("test")
class ModerationFlowIntegrationTest {

    @MockitoBean JavaMailSender mailSender;

    @Autowired AuthService authService;
    @Autowired ReportService reportService;
    @Autowired ModerationService moderationService;
    @Autowired PostAccessService postAccessService;
    @Autowired PostRepository postRepository;
    @Autowired UserRepository userRepository;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager txManager;

    @BeforeEach
    void quietMail() {
        when(mailSender.createMimeMessage()).thenReturn(new MimeMessage((Session) null));
    }

    private String newUser(String prefix) throws Exception {
        String email = prefix + System.nanoTime() + "@test.com";
        SignupRequest req = new SignupRequest();
        req.setEmail(email);
        req.setPassword("Passw0rd!");
        req.setFullName("Nguoi dung " + prefix);
        authService.registerUser(req);
        return email;
    }

    private User user(String email) {
        return userRepository.findByEmail(email).orElseThrow();
    }

    @Test
    @DisplayName("TC-MOD-035: Ẩn bài PUBLIC có 2 báo cáo với CSDL thật")
    void hidePostWithTwoReports() throws Exception {
        String author = newUser("it.mod.a");
        String reporterB = newUser("it.mod.b");
        String reporterC = newUser("it.mod.c");
        String moderator = newUser("it.mod.m");
        jdbc.update("UPDATE users SET role = 'ROLE_MODERATOR' WHERE email = ?", moderator);

        Post post = new Post();
        post.setUser(user(author));
        post.setCaption("Bài viết quảng cáo spam");
        post.setVisibility("PUBLIC");
        post.setModerationStatus("APPROVED");
        Long postId = postRepository.save(post).getId();
        TransactionTemplate tx = new TransactionTemplate(txManager);
        assertThat(tx.<Boolean>execute(st -> postAccessService.canView(postRepository.findById(postId).orElseThrow(), user(reporterB))))
                .isTrue();

        reportService.createReport(reporterB, new ReportRequest("POST", postId, "SPAM", null));
        reportService.createReport(reporterC, new ReportRequest("POST", postId, "OTHER", "Quảng cáo lừa đảo"));

        moderationService.hide(moderator, "POST", postId, "Spam quảng cáo");

        List<Map<String, Object>> reports = jdbc.queryForList(
                "SELECT status, resolution FROM reports WHERE target_type = 'POST' AND target_id = ?", postId);
        assertThat(reports).hasSize(2)
                .allSatisfy(r -> {
                    assertThat(r.get("status")).isEqualTo("RESOLVED");
                    assertThat(r.get("resolution")).isEqualTo("HIDDEN");
                });
        List<Map<String, Object>> actions = jdbc.queryForList(
                "SELECT action, report_count FROM moderation_actions WHERE target_type = 'POST' AND target_id = ?", postId);
        assertThat(actions).hasSize(1);
        assertThat(actions.get(0).get("action")).isEqualTo("HIDE");
        assertThat(((Number) actions.get(0).get("report_count")).intValue()).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT moderation_status FROM posts WHERE id = ?", String.class, postId))
                .isEqualTo("HIDDEN");

        // Người khác không còn xem được bài; tác giả vẫn xem được bài của mình
        assertThatThrownBy(() -> tx.executeWithoutResult(st -> postAccessService.requireViewablePost(postId, user(reporterB))))
                .isInstanceOf(NoSuchElementException.class);
        assertThat(tx.<Long>execute(st -> postAccessService.requireViewablePost(postId, user(author)).getId())).isEqualTo(postId);
    }

    private Long newPublicPost(String authorEmail) {
        Post post = new Post();
        post.setUser(user(authorEmail));
        post.setCaption("Bài viết kiểm thử phản hồi kiểm duyệt");
        post.setVisibility("PUBLIC");
        post.setModerationStatus("APPROVED");
        return postRepository.save(post).getId();
    }

    @Test
    @DisplayName("TC-MOD-027 (hồi quy BUG-7): phản hồi của thao tác ẩn trả các báo cáo đã RESOLVED, không còn PENDING")
    void hideResponseShowsResolvedReports() throws Exception {
        String author = newUser("it.mod9.a");
        String reporterB = newUser("it.mod9.b");
        String reporterC = newUser("it.mod9.c");
        String moderator = newUser("it.mod9.m");
        jdbc.update("UPDATE users SET role = 'ROLE_MODERATOR' WHERE email = ?", moderator);
        Long postId = newPublicPost(author);
        reportService.createReport(reporterB, new ReportRequest("POST", postId, "SPAM", null));
        reportService.createReport(reporterC, new ReportRequest("POST", postId, "SPAM", null));

        TargetDetail detail = moderationService.hide(moderator, "POST", postId, "Spam quảng cáo");

        assertThat(detail.hidden()).isTrue();
        assertThat(detail.reports()).hasSize(2).extracting(ReportInfo::status).containsOnly("RESOLVED");
    }

    @Test
    @DisplayName("TC-MOD-038 (hồi quy BUG-7): phản hồi của thao tác bỏ qua trả các báo cáo đã REJECTED")
    void dismissResponseShowsRejectedReports() throws Exception {
        String author = newUser("it.mod9d.a");
        String reporterB = newUser("it.mod9d.b");
        String moderator = newUser("it.mod9d.m");
        jdbc.update("UPDATE users SET role = 'ROLE_MODERATOR' WHERE email = ?", moderator);
        Long postId = newPublicPost(author);
        reportService.createReport(reporterB, new ReportRequest("POST", postId, "HARASSMENT", null));

        TargetDetail detail = moderationService.dismiss(moderator, "POST", postId, null);

        assertThat(detail.hidden()).isFalse();
        assertThat(detail.reports()).hasSize(1).extracting(ReportInfo::status).containsOnly("REJECTED");
    }
}
