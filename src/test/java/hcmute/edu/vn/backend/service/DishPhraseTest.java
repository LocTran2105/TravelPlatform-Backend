package hcmute.edu.vn.backend.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** Câu hỏi về một món cụ thể được nhận ra để tìm quán có tên chứa món đó (câu đã bỏ dấu, chữ thường). */
class DishPhraseTest {

    @Test
    void recognisesDishPhrases() {
        assertEquals("bun bo", GeminiAiService.detectDishPhrase("goi y 5 quan bun bo ngon"));
        assertEquals("cao lau", GeminiAiService.detectDishPhrase("an cao lau o dau ngon"));
        assertEquals("bun thit nuong", GeminiAiService.detectDishPhrase("quan bun thit nuong gan cho"));
    }

    @Test
    void ignoresGeneralRequestsAndLookAlikeWords() {
        assertNull(GeminiAiService.detectDishPhrase("goi y nha hang ngon"));
        assertNull(GeminiAiService.detectDishPhrase("di pho co hoi an")); // "phố cổ", không phải "phở"
    }
}
