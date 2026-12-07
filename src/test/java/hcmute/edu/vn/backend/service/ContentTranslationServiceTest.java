package hcmute.edu.vn.backend.service;

import hcmute.edu.vn.backend.entity.ContentTranslation;
import hcmute.edu.vn.backend.entity.Post;
import hcmute.edu.vn.backend.entity.PostComment;
import hcmute.edu.vn.backend.repository.ContentTranslationRepository;
import hcmute.edu.vn.backend.repository.PostCommentRepository;
import hcmute.edu.vn.backend.repository.UserRepository;
import hcmute.edu.vn.backend.security.AuthRateLimiter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

import java.util.NoSuchElementException;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** "Xem bản dịch": dùng lại bản đã lưu, dịch lại khi nội dung đổi, không dịch nội dung không được xem. */
class ContentTranslationServiceTest {

    private final ContentTranslationRepository translations = mock(ContentTranslationRepository.class);
    private final PostCommentRepository comments = mock(PostCommentRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final PostAccessService access = mock(PostAccessService.class);
    private final GeminiClient gemini = mock(GeminiClient.class);
    private final AuthRateLimiter limiter = mock(AuthRateLimiter.class);
    private ContentTranslationService service;

    private Post post;

    @BeforeEach
    void setUp() {
        service = new ContentTranslationService(translations, comments, users, access, gemini, limiter,
                JsonMapper.builder().build(), mock(PlatformTransactionManager.class));
        post = new Post();
        post.setId(7L);
        post.setCaption("Đà Lạt mùa này đẹp quá!");
        when(access.requireViewablePost(eq(7L), any())).thenReturn(post);
        when(translations.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    private void aiReplies(String json) {
        when(gemini.generate(anyString(), any(), any(), anyInt())).thenReturn(GeminiClient.GeminiResult.success(json));
    }

    @Test
    void dichLanDauRoiLuuLai() {
        aiReplies("{\"sourceLanguage\":\"vi\",\"translation\":\"Da Lat is so beautiful this season!\"}");

        var result = service.translate("post", 7L, "en", null, "ip:1.2.3.4");

        assertThat(result.translatedText()).isEqualTo("Da Lat is so beautiful this season!");
        assertThat(result.sourceLang()).isEqualTo("vi");
        assertThat(result.sameLanguage()).isFalse();
        verify(limiter).acquire(AuthRateLimiter.Rule.TRANSLATE, "ip:1.2.3.4");
        verify(translations).save(any());
    }

    @Test
    void banDichDaLuuThiKhongGoiAiNua() {
        ContentTranslation saved = new ContentTranslation();
        saved.setContentType("POST");
        saved.setContentId(7L);
        saved.setTargetLang("en");
        saved.setSourceLang("vi");
        saved.setSourceHash(ContentTranslationService.sha256(post.getCaption()));
        saved.setTranslatedText("Da Lat is so beautiful this season!");
        when(translations.findByContentTypeAndContentIdAndTargetLang("POST", 7L, "en")).thenReturn(Optional.of(saved));

        var result = service.translate("POST", 7L, "en-US", "a@test.com", "user:a@test.com");

        assertThat(result.translatedText()).isEqualTo("Da Lat is so beautiful this season!");
        verify(gemini, never()).generate(anyString(), any(), any(), anyInt());
        verify(limiter, never()).acquire(any(), anyString());
    }

    @Test
    void tacGiaSuaBaiThiDichLai() {
        ContentTranslation old = new ContentTranslation();
        old.setContentType("POST");
        old.setContentId(7L);
        old.setTargetLang("en");
        old.setSourceHash(ContentTranslationService.sha256("nội dung cũ"));
        old.setTranslatedText("old content");
        when(translations.findByContentTypeAndContentIdAndTargetLang("POST", 7L, "en")).thenReturn(Optional.of(old));
        aiReplies("{\"sourceLanguage\":\"vi\",\"translation\":\"Da Lat is so beautiful this season!\"}");

        var result = service.translate("post", 7L, "en", null, "ip:1");

        assertThat(result.translatedText()).isEqualTo("Da Lat is so beautiful this season!");
        assertThat(old.getSourceHash()).isEqualTo(ContentTranslationService.sha256(post.getCaption()));
    }

    @Test
    void binhLuanBiAnThiKhongDich() {
        PostComment hidden = new PostComment();
        hidden.setId(3L);
        hidden.setPost(post);
        hidden.setContent("spam");
        hidden.setStatus("HIDDEN");
        when(comments.findById(3L)).thenReturn(Optional.of(hidden));

        assertThatThrownBy(() -> service.translate("comment", 3L, "en", null, "ip:1"))
                .isInstanceOf(NoSuchElementException.class);
        verify(gemini, never()).generate(anyString(), any(), any(), anyInt());
    }

    @Test
    void binhLuanCuaBaiKhongXemDuocThiKhongDich() {
        Post privatePost = new Post();
        privatePost.setId(9L);
        PostComment comment = new PostComment();
        comment.setId(4L);
        comment.setPost(privatePost);
        comment.setContent("Hello");
        when(comments.findById(4L)).thenReturn(Optional.of(comment));
        when(access.requireViewablePost(eq(9L), any())).thenThrow(new NoSuchElementException("Không tìm thấy bài viết."));

        assertThatThrownBy(() -> service.translate("comment", 4L, "vi", null, "ip:1"))
                .isInstanceOf(NoSuchElementException.class);
    }

    @Test
    void aiLoiThiBao503VaKhongLuu() {
        when(gemini.generate(anyString(), any(), any(), anyInt()))
                .thenReturn(GeminiClient.GeminiResult.failure(429, "HTTP 429"));

        assertThatThrownBy(() -> service.translate("post", 7L, "en", null, "ip:1"))
                .isInstanceOf(ResponseStatusException.class);
        verify(translations, never()).save(any());
    }

    @Test
    void thamSoSai() {
        assertThatThrownBy(() -> service.translate("trip", 7L, "en", null, "ip:1"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.translate("post", 7L, "fr", null, "ip:1"))
                .isInstanceOf(IllegalArgumentException.class);
        post.setCaption("   ");
        assertThatThrownBy(() -> service.translate("post", 7L, "en", null, "ip:1"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
