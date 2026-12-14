package hcmute.edu.vn.backend.service;

import hcmute.edu.vn.backend.dto.TripSnapshot;
import hcmute.edu.vn.backend.entity.Post;
import hcmute.edu.vn.backend.entity.Trip;
import hcmute.edu.vn.backend.entity.User;
import hcmute.edu.vn.backend.repository.FollowRepository;
import hcmute.edu.vn.backend.repository.ImageRepository;
import hcmute.edu.vn.backend.repository.PostRepository;
import hcmute.edu.vn.backend.repository.PostStatsRepository;
import hcmute.edu.vn.backend.repository.TripRepository;
import hcmute.edu.vn.backend.repository.UserRepository;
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
import org.springframework.data.domain.Pageable;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Mô-đun SOC – kiểm thử đơn vị PostService (đăng, sửa, xóa bài; bảng tin; lịch trình trong bài; AC-SOC-01..03).
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PostServiceTest {

    private static final String A = "user.a@test.com";
    private static final String B = "user.b@test.com";

    @Mock PostRepository postRepository;
    @Mock UserRepository userRepository;
    @Mock ImageRepository imageRepository;
    @Mock CloudinaryService cloudinaryService;
    @Mock FollowRepository followRepository;
    @Mock PostStatsRepository postStatsRepository;
    @Mock TripRepository tripRepository;
    @Mock TripSnapshotService tripSnapshotService;
    @Mock TripCloneService tripCloneService;
    @Mock PostAccessService postAccessService;

    @InjectMocks PostService service;

    private User a, b;

    private static User user(long id, String email) {
        User u = new User();
        u.setId(id);
        u.setEmail(email);
        u.setUsername("u" + id);
        u.setFullName("User " + id);
        u.setStatus("ACTIVE");
        return u;
    }

    @BeforeEach
    void setUp() {
        a = user(1L, A);
        b = user(2L, B);
        when(userRepository.findByEmail(A)).thenReturn(Optional.of(a));
        when(userRepository.findByEmail(B)).thenReturn(Optional.of(b));
        when(postRepository.save(any(Post.class))).thenAnswer(inv -> {
            Post p = inv.getArgument(0);
            if (p.getId() == null) p.setId(50L);
            return p;
        });
    }

    private Post post(long id, User author, String caption) {
        Post p = new Post();
        p.setId(id);
        p.setUser(author);
        p.setCaption(caption);
        p.setVisibility("PUBLIC");
        p.setStatus("PUBLISHED");
        p.setModerationStatus("APPROVED");
        when(postRepository.findByIdAndStatus(id, "PUBLISHED")).thenReturn(Optional.of(p));
        return p;
    }

    private Post create(String caption, String location, String visibility, Long tripId, List<MultipartFile> files) throws Exception {
        return service.createPost(A, caption, location, null, null, null, visibility, tripId, files);
    }

    @Test
    @DisplayName("TC-SOC-001 (đơn vị): Đăng bài có nội dung → PUBLISHED, quyền hiển thị mặc định PUBLIC, nội dung được cắt khoảng trắng")
    void createTextPost() throws Exception {
        Post saved = create("  Đà Lạt mùa hoa  ", "Đà Lạt", null, null, null);
        assertThat(saved.getUser()).isSameAs(a);
        assertThat(saved.getCaption()).isEqualTo("Đà Lạt mùa hoa");
        assertThat(saved.getVisibility()).isEqualTo("PUBLIC");
        assertThat(saved.getStatus()).isEqualTo("PUBLISHED");
        verifyNoInteractions(cloudinaryService);
    }

    @Test
    @DisplayName("TC-SOC-002: Bài không có nội dung, ảnh/video hay lịch trình → từ chối, không lưu")
    void emptyPost_isRejected() {
        assertThatThrownBy(() -> create("   ", null, null, null, List.of()))
                .hasMessage("Bài viết cần có nội dung, ảnh/video hoặc lịch trình.");
        verify(postRepository, never()).save(any());
    }

    @Test
    @DisplayName("TC-SOC-003: Đính kèm 11 ảnh → từ chối (tối đa 10), không tải lên")
    void elevenFiles_areRejected() {
        List<MultipartFile> files = new ArrayList<>();
        for (int i = 0; i < 11; i++) files.add(new MockMultipartFile("files", i + ".jpg", "image/jpeg", new byte[]{1}));
        assertThatThrownBy(() -> create("Ảnh", null, null, null, files))
                .hasMessage("Mỗi bài chỉ được đăng tối đa 10 ảnh/video.");
        verifyNoInteractions(cloudinaryService);
        verify(postRepository, never()).save(any());
    }

    @Test
    @DisplayName("TC-SOC-004 (đơn vị): Quyền hiển thị lạ → từ chối; chữ thường được chuẩn hóa (friends → FRIENDS)")
    void visibility() throws Exception {
        assertThatThrownBy(() -> create("x", null, "SECRET", null, null)).hasMessage("Quyền hiển thị không hợp lệ.");
        assertThat(create("x", null, " friends ", null, null).getVisibility()).isEqualTo("FRIENDS");
    }

    @Test
    @DisplayName("TC-SOC-005: Tọa độ chỉ có vĩ độ, vĩ độ 91 hoặc số sao 6 → từ chối")
    void postData_isValidated() {
        assertThatThrownBy(() -> service.createPost(A, "x", null, 10.0, null, null, null, null, null))
                .hasMessage("Latitude và longitude phải được nhập cùng nhau.");
        assertThatThrownBy(() -> service.createPost(A, "x", null, 91.0, 100.0, null, null, null, null))
                .hasMessage("Latitude không hợp lệ.");
        assertThatThrownBy(() -> service.createPost(A, "x", null, null, null, 6, null, null, null))
                .hasMessage("Rating phải nằm trong khoảng từ 1 đến 5.");
        verify(postRepository, never()).save(any());
    }

    @Test
    @DisplayName("TC-SOC-006: Tên địa điểm của bài 256 ký tự → từ chối (cột 255 ký tự); đúng 255 ký tự được")
    void locationNameLength() throws Exception {
        assertThatThrownBy(() -> create("x", "a".repeat(256), null, null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Tên địa điểm tối đa 255 ký tự.");
        verify(postRepository, never()).save(any());
        assertThat(create("x", "a".repeat(255), null, null, null).getLocationName()).hasSize(255);
    }

    @Test
    @DisplayName("TC-SOC-007: Gắn chuyến đi của người khác vào bài → từ chối; chuyến của mình → chụp lịch trình vào bài")
    void attachTrip_mustBeOwn() throws Exception {
        Trip foreign = new Trip();
        foreign.setId(8L);
        foreign.setUser(b);
        when(tripRepository.findById(8L)).thenReturn(Optional.of(foreign));
        assertThatThrownBy(() -> create("x", null, null, 8L, null)).hasMessage("Bạn chỉ có thể gắn chuyến đi do chính mình tạo.");
        verify(tripSnapshotService, never()).capture(any());

        Trip own = new Trip();
        own.setId(9L);
        own.setUser(a);
        when(tripRepository.findById(9L)).thenReturn(Optional.of(own));
        create(null, null, null, 9L, null);
        verify(tripSnapshotService).capture(own);
    }

    @Test
    @DisplayName("TC-SOC-008 (đơn vị): Người khác sửa hoặc xóa bài → bị từ chối; bài không tồn tại → 404")
    void onlyAuthorEditsDeletes() {
        post(10L, a, "Của A");
        assertThatThrownBy(() -> service.updatePost(B, 10L, "Sửa trộm", null)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> service.deletePost(B, 10L)).isInstanceOf(AccessDeniedException.class);
        when(postRepository.findByIdAndStatus(404L, "PUBLISHED")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.deletePost(A, 404L)).isInstanceOf(NoSuchElementException.class);
        verify(postRepository, never()).save(any());
    }

    @Test
    @DisplayName("TC-SOC-009: Tác giả sửa nội dung và quyền hiển thị; xóa bài là xóa mềm (status DELETED)")
    void authorEditsAndSoftDeletes() {
        Post p = post(11L, a, "Cũ");
        service.updatePost(A, 11L, " Mới ", "private");
        assertThat(p.getCaption()).isEqualTo("Mới");
        assertThat(p.getVisibility()).isEqualTo("PRIVATE");

        service.deletePost(A, 11L);
        assertThat(p.getStatus()).isEqualTo("DELETED");
        verify(postRepository, never()).delete(any());
    }

    @Test
    @DisplayName("TC-SOC-010: Bài đã bị kiểm duyệt viên ẩn → tác giả không sửa được, nhưng vẫn xóa được")
    void hiddenPost_cannotBeEdited() {
        Post p = post(12L, a, "Bị ẩn");
        p.setModerationStatus("HIDDEN");
        assertThatThrownBy(() -> service.updatePost(A, 12L, "Sửa", null)).hasMessageContaining("đã bị kiểm duyệt viên ẩn");
        service.deletePost(A, 12L);
        assertThat(p.getStatus()).isEqualTo("DELETED");
    }

    @Test
    @DisplayName("TC-SOC-011: Bảng tin: size mặc định 10, tối đa 30; trang đầy thì hasMore và nextCursor = id bài cuối")
    void feedPaging() {
        assertThat(PostService.clampPageSize(null)).isEqualTo(10);
        assertThat(PostService.clampPageSize(0)).isEqualTo(10);
        assertThat(PostService.clampPageSize(100)).isEqualTo(30);

        List<Post> rows = List.of(post(30L, a, "3"), post(29L, a, "2"), post(28L, a, "1"));
        when(postRepository.findFeedPageForViewer(eq(1L), eq(Long.MAX_VALUE), any(Pageable.class))).thenReturn(rows);
        var page = service.getFeedPage(A, null, 2);
        assertThat(page.hasMore()).isTrue();
        assertThat(page.nextCursor()).isEqualTo("29");
        assertThat(page.items()).hasSize(2);

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(postRepository).findFeedPageForViewer(eq(1L), eq(Long.MAX_VALUE), pageable.capture());
        assertThat(pageable.getValue().getPageSize()).isEqualTo(3); // lấy dư 1 bài
    }

    @Test
    @DisplayName("TC-SOC-012: Gỡ lịch trình khỏi bài chỉ có lịch trình → từ chối; bài có nội dung thì gỡ được (xóa bản chụp)")
    void removeTripFromPost() {
        Post onlyTrip = post(13L, a, null);
        onlyTrip.setTripSnapshot(mock(TripSnapshot.class));
        assertThatThrownBy(() -> service.removePostTrip(A, 13L)).hasMessageContaining("Bài viết chỉ có lịch trình");

        Post withText = post(14L, a, "Có nội dung");
        withText.setTripSnapshot(mock(TripSnapshot.class));
        service.removePostTrip(A, 14L);
        assertThat(withText.getTripSnapshot()).isNull();
        assertThat(withText.getTrip()).isNull();
    }

    @Test
    @DisplayName("TC-SOC-013 (đơn vị): Sao chép lịch trình trong bài người xem được → tạo chuyến đi mới từ bản chụp; bài không xem được → 404")
    void copyTripFromPost() {
        Post p = post(15L, b, "Lịch trình hay");
        p.setTripSnapshot(mock(TripSnapshot.class));
        when(postAccessService.requireViewablePost(15L, a)).thenReturn(p);
        Trip copy = new Trip();
        copy.setId(77L);
        copy.setTitle("Bản sao");
        when(tripCloneService.copyFromSnapshot(eq(p), eq(a), any(), any())).thenReturn(copy);
        assertThat(service.copyTripFromPost(A, 15L, null).tripId()).isEqualTo(77L);

        when(postAccessService.requireViewablePost(16L, a)).thenThrow(new NoSuchElementException("Không tìm thấy bài viết."));
        assertThatThrownBy(() -> service.copyTripFromPost(A, 16L, null)).isInstanceOf(NoSuchElementException.class);
        verify(tripCloneService, never()).copy(any(), any(), any(), any());
        verify(postRepository, never()).findById(anyLong());
    }
}
