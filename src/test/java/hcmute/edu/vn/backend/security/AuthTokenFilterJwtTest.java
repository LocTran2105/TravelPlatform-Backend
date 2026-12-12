package hcmute.edu.vn.backend.security;

import hcmute.edu.vn.backend.entity.User;
import hcmute.edu.vn.backend.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Date;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** AC-AUTH-09: AuthTokenFilter chặn token hết hạn và token phát hành trước lần đổi mật khẩu. */
@ExtendWith(MockitoExtension.class)
class AuthTokenFilterJwtTest {

    private static final String TOKEN = "token-gia-lap";
    private static final String EMAIL = "user_a@test.com";

    @Mock JwtUtils jwtUtils;
    @Mock UserRepository userRepository;

    private AuthTokenFilter filter;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private MockFilterChain chain;

    @BeforeEach
    void setUp() {
        filter = new AuthTokenFilter(jwtUtils, userRepository);
        request = new MockHttpServletRequest("GET", "/api/users/profile");
        request.addHeader("Authorization", "Bearer " + TOKEN);
        response = new MockHttpServletResponse();
        chain = new MockFilterChain();
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    /** Token hợp lệ, của EMAIL, phát hành tại thời điểm issuedAt. */
    private void tokenIsValidAndIssuedAt(LocalDateTime issuedAt) {
        when(jwtUtils.validateJwtToken(TOKEN)).thenReturn(true);
        when(jwtUtils.getEmailFromToken(TOKEN)).thenReturn(EMAIL);
        when(jwtUtils.getIssuedAtFromToken(TOKEN))
                .thenReturn(Date.from(issuedAt.atZone(ZoneId.systemDefault()).toInstant()));
    }

    /** User đang hoạt động, đổi mật khẩu lần gần nhất lúc passwordChangedAt. */
    private void userChangedPasswordAt(LocalDateTime passwordChangedAt) {
        User user = new User();
        user.setEmail(EMAIL);
        user.setStatus("ACTIVE");
        user.setRole("ROLE_TRAVELLER");
        user.setPasswordChangedAt(passwordChangedAt);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
    }

    @Test
    @DisplayName("TC-AUTH-029: Token hết hạn bị AuthTokenFilter trả 401, không vào controller")
    void expiredToken_returns401() throws Exception {
        when(jwtUtils.validateJwtToken(TOKEN)).thenReturn(false); // JwtUtils báo token hết hạn

        filter.doFilter(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(chain.getRequest()).isNull();          // request không đi tiếp
        verifyNoInteractions(userRepository);               // không cần tra CSDL
    }

    @Test
    @DisplayName("TC-AUTH-048: Token phát hành trước lần đổi mật khẩu bị từ chối 401")
    void tokenIssuedBeforePasswordChange_returns401() throws Exception {
        LocalDateTime changedAt = LocalDateTime.now().withNano(0);
        tokenIsValidAndIssuedAt(changedAt.minusMinutes(5));  // token cũ
        userChangedPasswordAt(changedAt);

        filter.doFilter(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getContentAsString()).contains("message");
        assertThat(chain.getRequest()).isNull();
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    @DisplayName("Bổ sung TC-AUTH-048: Token phát hành sau lần đổi mật khẩu vẫn dùng được")
    void tokenIssuedAfterPasswordChange_passes() throws Exception {
        LocalDateTime changedAt = LocalDateTime.now().withNano(0).minusMinutes(5);
        tokenIsValidAndIssuedAt(changedAt.plusMinutes(1));   // đăng nhập lại sau khi đổi
        userChangedPasswordAt(changedAt);

        filter.doFilter(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(chain.getRequest()).isNotNull();       // request đi tiếp vào controller
        assertThat(SecurityContextHolder.getContext().getAuthentication().getName()).isEqualTo(EMAIL);
    }
}