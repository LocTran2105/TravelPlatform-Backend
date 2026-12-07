package hcmute.edu.vn.backend.service;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Từ khóa tiếng Anh để trợ lý AI nhận ra yêu cầu (tìm địa điểm / nơi ở / quán ăn / cà phê, tối ưu lộ trình,
 * ngân sách, "day 2", "tomorrow", "5 places"...) khi người dùng hỏi bằng tiếng Anh.
 * Chạy song song với bộ từ khóa tiếng Việt trong GeminiAiService: câu nào khớp một trong hai là được.
 *
 * Đầu vào là câu đã bỏ dấu, chữ thường; mọi so khớp theo nguyên từ (word boundary) để "eat" không khớp
 * "great", "inn" không khớp "dinner".
 */
final class ChatIntentEnglish {

    private ChatIntentEnglish() {
    }

    private static final Pattern ACCOMMODATION = words(
            "hotels?", "motels?", "hostels?", "homestays?", "resorts?", "guest\\s*houses?", "inns?", "villas?",
            "bungalows?", "lodges?", "lodging", "accommodations?", "airbnbs?", "bnbs?", "b b",
            "(?:place|places|somewhere|where) to (?:stay|sleep)", "stay overnight", "stay the night");

    private static final Pattern CAFE = words(
            "cafes?", "coffee", "coffee\\s*shops?", "coffee\\s*houses?", "tea\\s*houses?", "tea", "milk tea",
            "bubble tea", "juice bars?", "smoothies?");

    private static final Pattern RESTAURANT = words(
            "restaurants?", "eatery", "eateries", "food", "foods", "foodie", "eat", "eating", "dine", "dining",
            "dinner", "lunch", "breakfast", "brunch", "meals?", "cuisine", "dish", "dishes", "street food",
            "seafood", "bbq", "barbecue", "hot\\s*pots?", "noodles?", "snacks?", "vegetarian", "vegan",
            "steak\\s*(?:house)?s?", "pizza", "sushi", "buffets?", "bistros?", "diners?", "food courts?",
            "specialty", "specialties", "hungry", "banh mi");
    // Không có "pho" trần: bỏ dấu thì trùng "phố" ("pho co" = phố cổ); món phở nhận qua DISHES bên dưới

    private static final Pattern DISCOVERY = words(
            "places?", "attractions?", "sightseeing", "sights?", "landmarks?", "spots?", "things to (?:do|see)",
            "what to (?:do|see)", "where to go", "where (?:should|can|could) (?:i|we) go", "visit", "visiting",
            "worth (?:a )?visit(?:ing)?", "must see", "explore", "exploring", "famous", "tourist", "touristy",
            "hidden gems?", "viewpoints?", "scenic", "museums?", "beach", "beaches", "waterfalls?", "temples?",
            "pagodas?", "markets?", "parks?", "check in", "hang out");

    /** "Sắp xếp / lên lịch trình / phân tích": hỏi về lịch trình đang có, không phải tìm chỗ mới. */
    private static final Pattern NOT_DISCOVERY = words(
            "arrange", "rearrange", "organi[sz]e", "analy[sz]e", "analysis",
            "(?:make|create|build|draft) (?:an |a |the |my |our )?(?:itinerary|schedule)");

    /** Đi kèm "day N": hỏi gợi ý cho ngày đó. */
    private static final Pattern DAY_ASK = words(
            "should", "suggest\\w*", "recommend\\w*", "ideas?", "what to", "where", "what can", "anything",
            "plan for");

    private static final Pattern OPTIMIZE = words(
            "optimi[sz]e", "optimi[sz]ing", "optimi[sz]ation", "re\\s*order", "re\\s*ordering",
            "re\\s*arrange", "re\\s*organi[sz]e", "re\\s*sort", "best order", "(?:what|which) order",
            "optimal (?:order|route)", "(?:best|shortest|fastest|better|efficient|most efficient) route",
            "efficiently", "back\\s*track(?:ing)?", "zig\\s*zag(?:ging)?",
            "(?:save|less|minimi[sz]e|reduce) (?:travel|driving|commute|commuting|moving)(?: time)?",
            "order of (?:the )?(?:places|stops|visits)",
            "sort (?:the |my |our )?(?:itinerary|schedule|places|stops)");

    private static final Pattern BUDGET = words(
            "budget", "costs?", "expenses?", "spend", "spending", "prices?", "money", "afford",
            "how much (?:money|will|does|do|is|would|should|are)", "split (?:the )?(?:bill|costs?|money|expenses?)");

    private static final Pattern TOMORROW = words("tomorrow", "tmr", "tmrw");
    private static final Pattern TODAY = words("today", "tonight", "this (?:morning|afternoon|evening)");

    private static final Pattern NEAR_STAY = Pattern.compile(
            "\\b(?:near|around|close to|next to|nearby|walking distance (?:from|of|to))\\s+(?:the |our |my )?"
                    + "(?:hotel|homestay|resort|hostel|accommodation|guest\\s*house|villa|airbnb"
                    + "|(?:place|where) (?:we|i) (?:are |am )?stay(?:ing)?)\\b");

    private static final Map<String, Integer> NUMBER_WORDS = Map.ofEntries(
            Map.entry("one", 1), Map.entry("two", 2), Map.entry("three", 3), Map.entry("four", 4),
            Map.entry("five", 5), Map.entry("six", 6), Map.entry("seven", 7), Map.entry("eight", 8),
            Map.entry("nine", 9), Map.entry("ten", 10));
    private static final Map<String, Integer> ORDINALS = Map.ofEntries(
            Map.entry("first", 1), Map.entry("second", 2), Map.entry("third", 3), Map.entry("fourth", 4),
            Map.entry("fifth", 5), Map.entry("sixth", 6), Map.entry("seventh", 7), Map.entry("eighth", 8),
            Map.entry("ninth", 9), Map.entry("tenth", 10));
    private static final String NUMBER_ALT = String.join("|", NUMBER_WORDS.keySet());
    private static final String ORDINAL_ALT = String.join("|", ORDINALS.keySet());
    /** "day ten" bỏ dấu trùng "đây tên": sau "day" chỉ nhận số viết bằng chữ từ one tới nine. */
    private static final String DAY_WORD_ALT = NUMBER_WORDS.keySet().stream().filter(w -> !"ten".equals(w))
            .collect(Collectors.joining("|"));

    private static final Pattern DAY_NUMBER = Pattern.compile(
            "\\bday\\s*(?:no\\s*)?(\\d{1,2})\\b|\\b(\\d{1,2})(?:st|nd|rd|th)\\s+day\\b"
                    + "|\\bday\\s+(" + DAY_WORD_ALT + ")\\b|\\b(" + ORDINAL_ALT + ")\\s+day\\b");

    private static final String COUNTED = "(?:more |good |best |nice |great |top |other |cool |cheap |local )?"
            + "(?:places?|spots?|restaurants?|hotels?|cafes?|coffee shops?|attractions?|homestays?|resorts?"
            + "|hostels?|options?|suggestions?|ideas?|things|sights?|eateries|landmarks?|dishes)\\b";
    private static final Pattern COUNT_DIGITS = Pattern.compile("\\b(?:top )?(\\d{1,2}) " + COUNTED);
    private static final Pattern COUNT_WORDS = Pattern.compile("\\b(?:top )?(" + NUMBER_ALT + ") " + COUNTED);

    /** Món nói bằng tiếng Anh -> cụm tên quán tiếng Việt (đã bỏ dấu) để tìm theo tên. Cụ thể trước, chung sau. */
    private static final Map<Pattern, String> DISHES = new LinkedHashMap<>();

    static {
        DISHES.put(words("grilled pork (?:and )?(?:vermicelli|noodles?)"), "bun thit nuong");
        DISHES.put(words("(?:hue )?beef noodle soup", "hue beef noodles?", "bun bo hue"), "bun bo");
        DISHES.put(words("broken rice"), "com tam");
        DISHES.put(words("chicken rice"), "com ga");
        DISHES.put(words("beef pho"), "pho bo");
        DISHES.put(words("chicken pho"), "pho ga");
        // "pho" trần trùng "phố" khi bỏ dấu ("pho co" = phố cổ): chỉ nhận khi có ngữ cảnh rõ là món ăn
        DISHES.put(words("(?:eat|eating|try|bowl of|good|best|want|some|for) pho",
                "pho (?:restaurants?|shops?|places?|spots?|stalls?|noodles?)"), "pho");
        DISHES.put(words("vietnamese (?:baguette|sandwich)es?"), "banh mi");
        DISHES.put(words("(?:vietnamese |sizzling )+pancakes?"), "banh xeo");
        DISHES.put(words("quang noodles?"), "mi quang");
        DISHES.put(words("seafood"), "hai san");
    }

    static boolean accommodation(String text) {
        return find(ACCOMMODATION, text);
    }

    static boolean cafe(String text) {
        return find(CAFE, text);
    }

    static boolean restaurant(String text) {
        return find(RESTAURANT, text);
    }

    static boolean discovery(String text) {
        return find(DISCOVERY, text);
    }

    static boolean notDiscovery(String text) {
        return find(NOT_DISCOVERY, text);
    }

    static boolean dayAsk(String text) {
        return find(DAY_ASK, text);
    }

    static boolean optimize(String text) {
        return find(OPTIMIZE, text);
    }

    static boolean budget(String text) {
        return find(BUDGET, text);
    }

    static boolean tomorrow(String text) {
        return find(TOMORROW, text);
    }

    static boolean today(String text) {
        return find(TODAY, text);
    }

    static boolean nearStay(String text) {
        return find(NEAR_STAY, text);
    }

    /** "day 2", "day two", "2nd day", "second day" -> 2; không có thì null. */
    static Integer dayNumber(String text) {
        Matcher m = DAY_NUMBER.matcher(clean(text));
        if (!m.find()) return null;
        if (m.group(1) != null) return Integer.parseInt(m.group(1));
        if (m.group(2) != null) return Integer.parseInt(m.group(2));
        if (m.group(3) != null) return NUMBER_WORDS.get(m.group(3));
        return ORDINALS.get(m.group(4));
    }

    /** "5 places", "top 3 cafes", "three restaurants" -> số lượng; không có thì null. */
    static Integer count(String text) {
        String cleaned = clean(text);
        Matcher digits = COUNT_DIGITS.matcher(cleaned);
        if (digits.find()) return Integer.parseInt(digits.group(1));
        Matcher words = COUNT_WORDS.matcher(cleaned);
        if (words.find()) return NUMBER_WORDS.get(words.group(1));
        return null;
    }

    static String dish(String text) {
        String cleaned = clean(text);
        for (Map.Entry<Pattern, String> entry : DISHES.entrySet()) {
            if (entry.getKey().matcher(cleaned).find()) return entry.getValue();
        }
        return null;
    }

    private static boolean find(Pattern pattern, String text) {
        return text != null && pattern.matcher(clean(text)).find();
    }

    /** Chữ thường, chỉ còn a-z0-9 và một khoảng trắng giữa các từ ("re-order" -> "re order", "B&B" -> "b b"). */
    private static String clean(String text) {
        return text == null ? "" : text.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").trim();
    }

    private static Pattern words(String... phrases) {
        String alternatives = Arrays.stream(phrases).map(p -> p.replace(" ", "\\s+"))
                .collect(Collectors.joining("|"));
        return Pattern.compile("\\b(?:" + alternatives + ")\\b");
    }
}
