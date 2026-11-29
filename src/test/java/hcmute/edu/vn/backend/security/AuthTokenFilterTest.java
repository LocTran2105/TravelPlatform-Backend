package hcmute.edu.vn.backend.security;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AuthTokenFilterTest {

    @Test
    void escapeLyDoKhoaDeJsonHopLe() {
        assertEquals("Spam \\\"quảng cáo\\\"\\nlặp lại", AuthTokenFilter.jsonEscape("Spam \"quảng cáo\"\nlặp lại"));
        assertEquals("a\\\\b\\tc", AuthTokenFilter.jsonEscape("a\\b\tc"));
        assertEquals("\\u0001", AuthTokenFilter.jsonEscape("\u0001"));
        assertEquals("", AuthTokenFilter.jsonEscape(null));
    }
}
