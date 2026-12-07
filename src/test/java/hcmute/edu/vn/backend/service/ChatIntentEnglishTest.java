package hcmute.edu.vn.backend.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Trợ lý AI nhận ra yêu cầu khi người dùng hỏi bằng tiếng Anh, và câu tiếng Việt vẫn được hiểu như cũ. */
class ChatIntentEnglishTest {

    @Test
    void timDiaDiemBangTiengAnh() {
        assertTrue(GeminiAiService.isPlaceDiscoveryIntent("Suggest some places to visit in Da Lat"));
        assertTrue(GeminiAiService.isPlaceDiscoveryIntent("Where should we go this afternoon?"));
        assertTrue(GeminiAiService.isPlaceDiscoveryIntent("Any good restaurants nearby?"));
        assertTrue(GeminiAiService.isPlaceDiscoveryIntent("Find me a hotel near the beach"));
        assertTrue(GeminiAiService.isPlaceDiscoveryIntent("Where can I get coffee?"));
        assertTrue(GeminiAiService.isPlaceDiscoveryIntent("What should we do on day 2?"));
        assertTrue(GeminiAiService.isPlaceDiscoveryIntent("Ideas for the second day"));
    }

    @Test
    void cauKhongPhaiTimDiaDiem() {
        assertFalse(GeminiAiService.isPlaceDiscoveryIntent("How much is our budget so far?"));
        assertFalse(GeminiAiService.isPlaceDiscoveryIntent("Can you give me a summary of the trip?"));
        assertFalse(GeminiAiService.isPlaceDiscoveryIntent("Please arrange the places on day 1"));
        assertFalse(GeminiAiService.isPlaceDiscoveryIntent("That sounds great, thanks"), "'eat' nằm trong 'great'");
    }

    @Test
    void toiUuVaNganSachBangTiengAnh() {
        assertTrue(GeminiAiService.isOptimizeIntent("Optimize my itinerary"));
        assertTrue(GeminiAiService.isOptimizeIntent("What order should we visit these in?"));
        assertTrue(GeminiAiService.isOptimizeIntent("Can you re-order day 2 to avoid backtracking?"));
        assertFalse(GeminiAiService.isOptimizeIntent("Suggest some cafes"));

        assertTrue(GeminiAiService.isBudgetIntent("How much will this trip cost?"));
        assertTrue(GeminiAiService.isBudgetIntent("Help me split the bill"));
        assertFalse(GeminiAiService.isBudgetIntent("Suggest some cafes"));
    }

    @Test
    void ngayVaSoLuongBangTiengAnh() {
        assertEquals(2, GeminiAiService.requestedDayNumber("what to do on day 2"));
        assertEquals(3, GeminiAiService.requestedDayNumber("plans for the 3rd day"));
        assertEquals(2, GeminiAiService.requestedDayNumber("ideas for day two"));
        assertEquals(1, GeminiAiService.requestedDayNumber("first day ideas"));
        assertNull(GeminiAiService.requestedDayNumber("what to do today"), "'today' không phải 'day N'");
        assertNull(GeminiAiService.requestedDayNumber("day ten quan la gi"), "'đây tên' bỏ dấu");

        assertTrue(ChatIntentEnglish.tomorrow("where to eat tomorrow"));
        assertTrue(ChatIntentEnglish.today("cafes for this afternoon"));
        assertTrue(ChatIntentEnglish.nearStay("restaurants near our hotel"));

        assertEquals(3, ChatIntentEnglish.count("suggest 3 cafes"));
        assertEquals(5, ChatIntentEnglish.count("top 5 places"));
        assertEquals(4, ChatIntentEnglish.count("four good restaurants please"));
        assertNull(ChatIntentEnglish.count("a 2 day trip"));
    }

    @Test
    void nhomDiaDiemVaMonAnBangTiengAnh() {
        assertTrue(ChatIntentEnglish.accommodation("where to stay"));
        assertTrue(ChatIntentEnglish.accommodation("cheap guesthouses"));
        assertTrue(ChatIntentEnglish.cafe("a nice coffee shop"));
        assertTrue(ChatIntentEnglish.restaurant("where to eat dinner"));
        assertFalse(ChatIntentEnglish.restaurant("dinosaur museum"));

        assertEquals("com tam", GeminiAiService.detectDishPhrase("best broken rice in town"));
        assertEquals("pho bo", GeminiAiService.detectDishPhrase("where to get beef pho"));
        assertEquals("pho", GeminiAiService.detectDishPhrase("i want to eat pho"));
        assertEquals("hai san", GeminiAiService.detectDishPhrase("fresh seafood restaurants"));
        assertNull(GeminiAiService.detectDishPhrase("walk around pho co"), "'phố cổ' không phải 'phở'");
    }

    @Test
    void cauTiengVietVanNhuCu() {
        assertTrue(GeminiAiService.isPlaceDiscoveryIntent("Gợi ý vài quán cà phê đẹp"));
        assertTrue(GeminiAiService.isPlaceDiscoveryIntent("Ngày 2 nên đi đâu?"));
        assertTrue(GeminiAiService.isPlaceDiscoveryIntent("Có chỗ check-in nào đẹp không"));
        assertFalse(GeminiAiService.isPlaceDiscoveryIntent("Sắp xếp lịch trình ngày 1 giúp mình"));
        assertTrue(GeminiAiService.isOptimizeIntent("Tối ưu lộ trình ngày 2"));
        assertTrue(GeminiAiService.isBudgetIntent("Ngân sách còn bao nhiêu?"));
        assertEquals(2, GeminiAiService.requestedDayNumber("ngay thu 2 nen di dau"));
        // So theo nguyên âm tiết: "cần tới" không bị hiểu là "ăn tối"
        assertFalse(GeminiAiService.isPlaceDiscoveryIntent("Mình cần tới đó lúc mấy giờ?"));
    }
}
