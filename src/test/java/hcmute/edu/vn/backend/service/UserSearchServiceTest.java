package hcmute.edu.vn.backend.service;

import hcmute.edu.vn.backend.dto.UserSearchResultDTO;
import hcmute.edu.vn.backend.entity.User;
import hcmute.edu.vn.backend.repository.UserSearchRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.domain.Pageable;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Mô-đun USER – kiểm thử đơn vị UserSearchService: chuẩn hóa từ khóa và giới hạn kết quả (UC_09, AC-USER-02). */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class UserSearchServiceTest {

    @Mock UserSearchRepository repository;

    @InjectMocks UserSearchService service;

    /** Gọi tìm kiếm rồi trả các tham số thật sự gửi xuống truy vấn: [usernameExact, usernameContains, nameContains], kèm Pageable. */
    private record Sent(String usernameExact, String usernameContains, String nameContains, Pageable page) {
    }

    private Sent search(String query, int limit) {
        service.searchByUsername(query, limit);
        ArgumentCaptor<String> exact = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> contains = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> name = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Pageable> page = ArgumentCaptor.forClass(Pageable.class);
        verify(repository).searchActiveByUsernameOrName(exact.capture(), anyString(), contains.capture(),
                anyString(), anyString(), name.capture(), page.capture());
        return new Sent(exact.getValue(), contains.getValue(), name.getValue(), page.getValue());
    }

    @Test
    @DisplayName("TC-USER-005 (đơn vị): Từ khóa bỏ @ đầu, gộp khoảng trắng, không phân biệt hoa thường; kết quả chỉ có thông tin công khai")
    void normalizesKeyword() {
        User u = new User();
        u.setId(5L);
        u.setUsername("nu_lan");
        u.setFullName("Trịnh Ngọc Lan");
        u.setEmail("nu.lan@test.com");
        when(repository.searchActiveByUsernameOrName(any(), any(), any(), any(), any(), any(), any())).thenReturn(List.of(u));

        List<UserSearchResultDTO> found = service.searchByUsername("  @Trinh   NGOC ", 10);

        assertThat(found).containsExactly(new UserSearchResultDTO(5L, "nu_lan", "Trịnh Ngọc Lan", ""));
        verify(repository).searchActiveByUsernameOrName(
                org.mockito.ArgumentMatchers.eq("trinhngoc"), any(), any(),
                org.mockito.ArgumentMatchers.eq("trinh ngoc%"), any(), any(), any());
    }

    @ParameterizedTest(name = "[{index}] từ khóa \"{0}\"")
    @NullSource
    @ValueSource(strings = {"", "   ", "@", "@@ "})
    @DisplayName("TC-USER-008: Từ khóa trống hoặc chỉ có @ → danh sách rỗng, không truy vấn CSDL")
    void blankKeyword(String query) {
        assertThat(service.searchByUsername(query, 10)).isEmpty();
        verifyNoInteractions(repository);
    }

    @ParameterizedTest(name = "limit {0} → {1} kết quả tối đa")
    @CsvSource({"-1,10", "0,10", "1,1", "20,20", "21,20"})
    @DisplayName("TC-USER-009: Số kết quả: mặc định 10, tối đa 20 (biên 20 và 21)")
    void limitBoundaries(int limit, int expected) {
        assertThat(search("lan", limit).page().getPageSize()).isEqualTo(expected);
    }

    @ParameterizedTest(name = "từ khóa {0} ký tự → dùng {1} ký tự")
    @CsvSource({"50,50", "51,50"})
    @DisplayName("TC-USER-009: Từ khóa dài tối đa 50 ký tự, phần dư bị cắt")
    void keywordLengthBoundary(int length, int used) {
        assertThat(search("a".repeat(length), 10).usernameExact()).hasSize(used);
    }

    @Test
    @DisplayName("TC-USER-028: Ký tự đại diện của SQL (% và _) được coi là ký tự thường; từ khóa có dấu chỉ so với họ tên")
    void escapesWildcards() {
        assertThat(search("nu_l", 10).usernameContains()).isEqualTo("%nu!_l%");
    }

    @Test
    @DisplayName("TC-USER-028: Từ khóa \"%\" không khớp mọi tài khoản")
    void percentIsNotWildcard() {
        Sent sent = search("%", 10);
        assertThat(sent.nameContains()).isEqualTo("%!%%");
        assertThat(sent.usernameContains()).isEqualTo("%!!%"); // không thể là username → điều kiện username bị tắt
    }
}
