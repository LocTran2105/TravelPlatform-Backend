package hcmute.edu.vn.backend.service;

import hcmute.edu.vn.backend.dto.AiChatRequest;
import hcmute.edu.vn.backend.dto.TripContextDTO;
import hcmute.edu.vn.backend.entity.AiConversation;
import hcmute.edu.vn.backend.entity.AiMessage;
import hcmute.edu.vn.backend.entity.User;
import hcmute.edu.vn.backend.repository.AiConversationRepository;
import hcmute.edu.vn.backend.repository.AiMessageRepository;
import hcmute.edu.vn.backend.repository.PlaceRepository;
import hcmute.edu.vn.backend.repository.PlaceReviewRepository;
import hcmute.edu.vn.backend.repository.UserRepository;
import hcmute.edu.vn.backend.service.itinerary.ItineraryOptimizationService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Mô-đun AI – trợ lý AI trong chuyến đi (GeminiAiService, AiRateLimiter; AC-AI-01..03).
 * Gemini được giả lập (GeminiClient) nên không gọi mạng và không tốn hạn mức.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AiAssistantServiceTest {

    private static final String EMAIL = "user.a@test.com";
    private static final String GENERAL = "Thời tiết tháng mười hai thế nào, cần mang áo ấm không?";
    private final JsonMapper realJson = JsonMapper.builder().build();

    @Mock AiToolExecutor toolExecutor;
    @Mock GeminiClient geminiClient;
    @Mock UserRepository userRepository;
    @Mock PlaceRepository placeRepository;
    @Mock PlaceReviewRepository placeReviewRepository;
    @Mock RecommendationService recommendationService;
    @Mock TripContextService tripContextService;
    @Mock TripAccessService tripAccessService;
    @Mock AiConversationRepository conversationRepository;
    @Mock AiMessageRepository messageRepository;
    @Mock JsonMapper jsonMapper;
    @Mock AiRateLimiter aiRateLimiter;
    @Mock ItineraryOptimizationService itineraryOptimizationService;

    @InjectMocks GeminiAiService service;

    private User user;

    @BeforeEach
    void setUp() {
        user = new User();
        user.setId(1L);
        user.setEmail(EMAIL);
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                EMAIL, null, List.of(new SimpleGrantedAuthority("ROLE_TRAVELLER"))));

        when(tripContextService.loadContextForMember(10L, EMAIL)).thenReturn(TripContextDTO.builder()
                .tripId(10L).title("Đà Lạt 3N2Đ").destination("Đà Lạt").memberCount(2).tripDays(List.of()).build());
        when(conversationRepository.findByTripIdAndUserId(10L, 1L)).thenReturn(Optional.empty());
        when(conversationRepository.save(any(AiConversation.class))).thenAnswer(inv -> {
            AiConversation c = inv.getArgument(0);
            c.setId(500L);
            return c;
        });
        when(messageRepository.findByConversationIdOrderByCreatedAtAsc(anyLong())).thenReturn(List.of());
        when(aiRateLimiter.tryAcquire(1L)).thenReturn(true);
        when(aiRateLimiter.describeLimit()).thenReturn("tối đa 8 lượt/5 phút, 60 lượt/ngày");
        when(jsonMapper.readTree(anyString())).thenAnswer(inv -> realJson.readTree((String) inv.getArgument(0)));
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    private static AiChatRequest chat(String message) {
        AiChatRequest r = new AiChatRequest();
        r.setTripId(10L);
        r.setUserMessage(message);
        return r;
    }

    private void geminiReturns(boolean ok, String text, int status) {
        when(geminiClient.generate(anyString(), anyList(), any(), anyInt()))
                .thenReturn(new GeminiClient.GeminiResult(ok, text, status, ok ? null : "lỗi"));
    }

    @Test
    @DisplayName("TC-AI-001 (đơn vị): Hỏi đáp chung → gọi Gemini với ngữ cảnh chuyến đi; câu trả lời bỏ markdown; lưu tin USER và AI")
    void generalChat() {
        geminiReturns(true, "{\"reply\":\"**Tháng 12** Đà Lạt lạnh, nên mang áo ấm.\",\"places\":[]}", 200);
        var res = service.processChat(chat(GENERAL));

        assertThat(res.getConversationId()).isEqualTo(500L);
        assertThat(res.getAssistantMessage()).isEqualTo("Tháng 12 Đà Lạt lạnh, nên mang áo ấm.");
        assertThat(res.isRequiresConfirmation()).isFalse();
        ArgumentCaptor<String> system = ArgumentCaptor.forClass(String.class);
        verify(geminiClient).generate(system.capture(), anyList(), any(), anyInt());
        assertThat(system.getValue()).contains("Đà Lạt").contains("Chỉ hỗ trợ nội dung liên quan đến chuyến đi");
        ArgumentCaptor<AiMessage> saved = ArgumentCaptor.forClass(AiMessage.class);
        verify(messageRepository, times(2)).save(saved.capture());
        assertThat(saved.getAllValues()).extracting(AiMessage::getSenderType).containsExactly("USER", "AI");
    }

    @Test
    @DisplayName("TC-AI-002: Tin nhắn trống hoặc thiếu chuyến đi → từ chối, không gọi Gemini")
    void emptyMessage() {
        assertThatThrownBy(() -> service.processChat(chat("   "))).hasMessage("Tin nhắn không được để trống.");
        AiChatRequest noTrip = chat("Xin chào");
        noTrip.setTripId(null);
        assertThatThrownBy(() -> service.processChat(noTrip)).hasMessage("Thiếu tripId trong yêu cầu AI Chat.");
        verify(geminiClient, never()).generate(anyString(), anyList(), any(), anyInt());
    }

    @Test
    @DisplayName("TC-AI-003: Chưa đăng nhập → bị từ chối; người ngoài chuyến đi → lỗi quyền, không lưu tin nhắn")
    void accessControl() {
        SecurityContextHolder.clearContext();
        assertThatThrownBy(() -> service.processChat(chat(GENERAL))).isInstanceOf(AccessDeniedException.class);

        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                EMAIL, null, List.of(new SimpleGrantedAuthority("ROLE_TRAVELLER"))));
        when(tripContextService.loadContextForMember(10L, EMAIL))
                .thenThrow(new TripAccessException(org.springframework.http.HttpStatus.FORBIDDEN, "Bạn không có quyền"));
        assertThatThrownBy(() -> service.processChat(chat(GENERAL))).isInstanceOf(TripAccessException.class);
        when(tripAccessService.requireMember(10L, EMAIL))
                .thenThrow(new TripAccessException(org.springframework.http.HttpStatus.FORBIDDEN, "Bạn không có quyền"));
        assertThatThrownBy(() -> service.getConversationHistory(10L)).isInstanceOf(TripAccessException.class);
        verify(messageRepository, never()).save(any());
    }

    @Test
    @DisplayName("TC-AI-004: Vượt giới hạn lượt hỏi → không gọi Gemini, trả thông báo hết lượt kèm hạn mức")
    void rateLimited() {
        when(aiRateLimiter.tryAcquire(1L)).thenReturn(false);
        var res = service.processChat(chat(GENERAL));
        assertThat(res.getAssistantMessage()).contains("hết lượt hỏi AI").contains("tối đa 8 lượt/5 phút");
        verify(geminiClient, never()).generate(anyString(), anyList(), any(), anyInt());
    }

    @Test
    @DisplayName("TC-AI-005: Gemini lỗi 429/503 → báo quá tải; lỗi khác → báo chưa kết nối; không văng lỗi ra người dùng")
    void geminiFailure() {
        geminiReturns(false, null, 429);
        assertThat(service.processChat(chat(GENERAL)).getAssistantMessage()).contains("quá tải");
        geminiReturns(false, null, 500);
        assertThat(service.processChat(chat(GENERAL)).getAssistantMessage()).contains("chưa kết nối được trợ lý AI");
    }

    @Test
    @DisplayName("TC-AI-006: Tin nhắn 1500 ký tự → chỉ lưu và gửi 1000 ký tự đầu; JSON hỏng → dùng nguyên văn câu trả lời")
    void longMessageAndBrokenJson() {
        geminiReturns(true, "Câu trả lời không phải JSON", 200);
        var res = service.processChat(chat("a".repeat(1500)));
        assertThat(res.getAssistantMessage()).isEqualTo("Câu trả lời không phải JSON");
        ArgumentCaptor<AiMessage> saved = ArgumentCaptor.forClass(AiMessage.class);
        verify(messageRepository, times(2)).save(saved.capture());
        assertThat(saved.getAllValues().get(0).getContent()).hasSize(1000);
    }

    @Test
    @DisplayName("TC-AI-007: Lịch sử trò chuyện: chưa có → rỗng; có → chỉ trả tin USER/AI theo thứ tự")
    void history() {
        assertThat(service.getConversationHistory(10L).getHistory()).isEmpty();

        AiConversation conv = AiConversation.builder().tripId(10L).userId(1L).status("ACTIVE").build();
        conv.setId(500L);
        when(conversationRepository.findByTripIdAndUserId(10L, 1L)).thenReturn(Optional.of(conv));
        when(messageRepository.findByConversationIdOrderByCreatedAtAsc(500L)).thenReturn(List.of(
                AiMessage.builder().id(1L).senderType("USER").content("Hỏi").build(),
                AiMessage.builder().id(2L).senderType("SYSTEM").content("nội bộ").build(),
                AiMessage.builder().id(3L).senderType("AI").content("Đáp").build()));
        var history = service.getConversationHistory(10L).getHistory();
        assertThat(history).extracting(h -> h.getSender()).containsExactly("user", "ai");
        assertThat(history).extracting(h -> h.getText()).containsExactly("Hỏi", "Đáp");
    }

    @Test
    @DisplayName("TC-AI-008: Nhận diện ý định: tối ưu lộ trình / tìm địa điểm / câu hỏi chung (“gợi ý ngân sách” không phải tìm địa điểm)")
    void intents() {
        assertThat(GeminiAiService.isOptimizeIntent("Tối ưu lộ trình ngày 2 giúp mình")).isTrue();
        assertThat(GeminiAiService.isOptimizeIntent(GENERAL)).isFalse();
        assertThat(GeminiAiService.isPlaceDiscoveryIntent("Gợi ý địa điểm tham quan nổi tiếng")).isTrue();
        assertThat(GeminiAiService.isPlaceDiscoveryIntent("Ngày 2 nên đi đâu?")).isTrue();
        assertThat(GeminiAiService.isPlaceDiscoveryIntent("Gợi ý ngân sách cho cả nhóm")).isFalse();
        assertThat(GeminiAiService.isPlaceDiscoveryIntent("Sắp xếp lịch trình địa điểm hợp lý")).isFalse();
    }

    @Test
    @DisplayName("TC-AI-009: Giới hạn lượt AI: 8 lượt/5 phút mỗi người; lượt 9 bị chặn; người khác không bị ảnh hưởng; khách không có lượt")
    void rateLimiter() {
        AiRateLimiter limiter = new AiRateLimiter();
        ReflectionTestUtils.setField(limiter, "maxPerWindow", 8);
        ReflectionTestUtils.setField(limiter, "windowMinutes", 5L);
        ReflectionTestUtils.setField(limiter, "maxPerDay", 60);
        for (int i = 0; i < 8; i++) assertThat(limiter.tryAcquire(1L)).isTrue();
        assertThat(limiter.tryAcquire(1L)).isFalse();
        assertThat(limiter.tryAcquire(2L)).isTrue();
        assertThat(limiter.tryAcquire(null)).isFalse();

        AiRateLimiter daily = new AiRateLimiter();
        ReflectionTestUtils.setField(daily, "maxPerWindow", 100);
        ReflectionTestUtils.setField(daily, "windowMinutes", 5L);
        ReflectionTestUtils.setField(daily, "maxPerDay", 3);
        for (int i = 0; i < 3; i++) assertThat(daily.tryAcquire(1L)).isTrue();
        assertThat(daily.tryAcquire(1L)).isFalse();
    }

    @Test
    @DisplayName("TC-AI-010: Câu hỏi tối ưu lộ trình được xử lý bằng thuật toán, không gọi Gemini và không tốn lượt AI")
    void optimizeIntent_doesNotCallGemini() {
        when(itineraryOptimizationService.optimize(eq(10L), any(), eq(EMAIL))).thenThrow(new IllegalStateException("không có điểm"));
        var res = service.processChat(chat("Sắp xếp lại lịch trình cho đỡ vòng"));
        assertThat(res.getAssistantMessage()).contains("chưa tối ưu được lộ trình");
        verify(geminiClient, never()).generate(anyString(), anyList(), any(), anyInt());
    }
}
