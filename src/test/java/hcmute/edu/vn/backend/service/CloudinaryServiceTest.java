package hcmute.edu.vn.backend.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class CloudinaryServiceTest {

    @ParameterizedTest(name = "\"{0}\" → \"{1}\"")
    @CsvSource(value = {
            "trip_covers|trip_covers",
            "/trip_covers/|trip_covers",
            "///a/b///|a/b",
            "a/b|a/b",
            "///|''",
            "''|''"
    }, delimiter = '|')
    @DisplayName("Tên thư mục upload: bỏ dấu '/' ở đầu và cuối, giữ '/' ở giữa")
    void stripSlashes(String input, String expected) {
        assertThat(CloudinaryService.stripSlashes(input)).isEqualTo(expected);
    }
}
