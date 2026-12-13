package hcmute.edu.vn.backend.security;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Autowired
    private AuthTokenFilter authTokenFilter;

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .cors(Customizer.withDefaults())
                .sessionManagement(session -> session
                        .sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(
                                "/api/auth/**",
                                "/api/public/**",
                                "/api/map/alerts/approved",
                                "/error"
                        ).permitAll()
                        // Docker/Caddy kiểm tra backend còn sống (chỉ trả {"status":"UP"}, không lộ chi tiết)
                        .requestMatchers(HttpMethod.GET, "/actuator/health", "/actuator/health/**").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/posts").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/posts/near").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/posts/{id:\\d+}").permitAll()
                        // Khách xem được bình luận của bài PUBLIC (quyền xem vẫn
                        // được CommentService kiểm tra theo từng bài).
                        .requestMatchers(HttpMethod.GET, "/api/posts/*/comments").permitAll()
                        // Khách xem trước được lịch trình trong bài (PostService kiểm tra quyền
                        // xem bài viết). Sao chép vẫn phải đăng nhập.
                        .requestMatchers(HttpMethod.GET, "/api/posts/*/trip").permitAll()
                        // "Xem bản dịch" bài viết / bình luận: ai xem được bài thì dịch được (service kiểm tra quyền)
                        .requestMatchers(HttpMethod.GET, "/api/translations/*/*").permitAll()
                        // Bấm vào icon trên nền bản đồ ở Trang chủ (khách chưa đăng nhập cũng dùng): chỉ đọc Place công khai
                        .requestMatchers(HttpMethod.GET, "/api/v1/places/at").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/trips/*/reviews").permitAll()
                        // Bài tuyển kiểm duyệt viên: khách xem được (nộp / rút đơn vẫn phải đăng nhập)
                        .requestMatchers(HttpMethod.GET,
                                "/api/moderator-recruitments",
                                "/api/moderator-recruitments/*"
                        ).permitAll()
                        // Người cầm link mời được xem trước lời mời khi chưa đăng nhập
                        // (token là chuỗi ngẫu nhiên 256 bit nên không đoán được).
                        .requestMatchers(HttpMethod.GET, "/api/invitations/preview/*").permitAll()
                        // Tương tự cho link chia sẻ chuyến đi (token ngẫu nhiên 256 bit)
                        .requestMatchers(HttpMethod.GET, "/api/share/preview/*").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/trips/user/*").permitAll()
                        .requestMatchers(HttpMethod.GET,
                                "/api/social/users/*/followers",
                                "/api/social/users/*/following"
                        ).permitAll()
                        .requestMatchers(HttpMethod.GET,
                                "/api/social/users/*/followers",
                                "/api/social/users/*/following",
                                "/api/social/users/*/follow-info"
                        ).permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/posts/user/*").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/users/profile").authenticated()
                        .requestMatchers(HttpMethod.GET, "/api/users/*").permitAll()
                        .requestMatchers("/api/admin/**").hasAuthority("ROLE_ADMIN")
                        // Kiểm duyệt nội dung: kiểm duyệt viên và quản trị viên
                        .requestMatchers("/api/moderation/**").hasAnyAuthority("ROLE_MODERATOR", "ROLE_ADMIN")
                        .requestMatchers("/api/partner/**").hasAuthority("ROLE_PARTNER")
                        // /api/partner-applications/** không nằm trong matcher ROLE_PARTNER:
                        // traveller đã đăng nhập được phép gửi đơn đăng ký đối tác.
                        .anyRequest().authenticated()
                );

        http.addFilterBefore(authTokenFilter, UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }
}