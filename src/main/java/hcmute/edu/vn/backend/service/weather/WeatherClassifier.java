package hcmute.edu.vn.backend.service.weather;

import java.util.Locale;

/**
 * Quy dữ liệu của từng nguồn về một "loại thời tiết" chung để giao diện vẽ hiệu ứng:
 * STORM, THUNDER, SNOW, RAIN, FOG, WIND, CLOUDY, PARTLY, SUNNY, CLEAR_NIGHT.
 *
 * Ngưỡng gió theo thang Beaufort (cấp 8 = 62 km/h là ngưỡng gió bão của Việt Nam);
 * cường độ mưa theo mm/giờ (nhỏ < 2,5; vừa < 7,6; to >= 7,6).
 */
public final class WeatherClassifier {

    public static final String STORM = "STORM";
    public static final String THUNDER = "THUNDER";
    public static final String SNOW = "SNOW";
    public static final String RAIN = "RAIN";
    public static final String FOG = "FOG";
    public static final String WIND = "WIND";
    public static final String CLOUDY = "CLOUDY";
    public static final String PARTLY = "PARTLY";
    public static final String SUNNY = "SUNNY";
    public static final String CLEAR_NIGHT = "CLEAR_NIGHT";

    /** Gió trung bình >= cấp 8 hoặc giật >= cấp 9: coi là gió bão. */
    static final double STORM_WIND_KMH = 62;
    static final double STORM_GUST_KMH = 75;
    /** Gió cấp 5-6 trở lên: đáng nhắc (đi xe máy, đèo, biển). */
    static final double STRONG_WIND_KMH = 30;
    static final double STRONG_GUST_KMH = 45;
    /** Xác suất mưa từ mức này trở lên thì hiện là "có thể mưa" dù mã thời tiết là có mây. */
    static final int LIKELY_RAIN_PROBABILITY = 55;

    public record Result(String kind, String label) { }

    private WeatherClassifier() { }

    /** Mã thời tiết WMO (Open-Meteo). Các số đo có thể null. */
    public static Result fromWmo(Integer code, Integer probability, Double precipitation, Integer cloudCover,
                                 Double wind, Double gust, Boolean isDay) {
        int c = code == null ? -1 : code;
        String base;
        if (c >= 95) base = THUNDER;
        else if ((c >= 71 && c <= 77) || c == 85 || c == 86) base = SNOW;
        else if ((c >= 51 && c <= 67) || (c >= 80 && c <= 82)) base = RAIN;
        else if (c == 45 || c == 48) base = FOG;
        else if (c == 3) base = CLOUDY;
        else if (c == 1 || c == 2) base = PARTLY;
        else if (c == 0) base = Boolean.FALSE.equals(isDay) ? CLEAR_NIGHT : SUNNY;
        else base = cloudCover != null && cloudCover >= 85 ? CLOUDY : PARTLY;
        return finish(base, probability, precipitation, cloudCover, wind, gust, isDay);
    }

    /** symbol_code của MET Norway, vd. "lightrainshowers_day", "rainandthunder", "partlycloudy_night". */
    public static Result fromMetSymbol(String symbol, Double precipitation, Integer cloudCover,
                                       Double wind, Double gust, Boolean isDay) {
        String s = symbol == null ? "" : symbol.toLowerCase(Locale.ROOT);
        boolean night = s.endsWith("_night") || Boolean.FALSE.equals(isDay);
        String base;
        if (s.contains("thunder")) base = THUNDER;
        else if (s.contains("snow") || s.contains("sleet")) base = SNOW;
        else if (s.contains("rain")) base = RAIN;
        else if (s.startsWith("fog")) base = FOG;
        else if (s.startsWith("cloudy")) base = CLOUDY;
        else if (s.startsWith("partlycloudy") || s.startsWith("fair")) base = PARTLY;
        else if (s.startsWith("clearsky")) base = night ? CLEAR_NIGHT : SUNNY;
        else base = cloudCover != null && cloudCover >= 85 ? CLOUDY : PARTLY;
        return finish(base, null, precipitation, cloudCover, wind, gust, night ? Boolean.FALSE : isDay);
    }

    private static Result finish(String base, Integer probability, Double precipitation, Integer cloudCover,
                                 Double wind, Double gust, Boolean isDay) {
        double w = wind == null ? 0 : wind;
        double g = gust == null ? 0 : gust;
        String kind = base;
        if (w >= STORM_WIND_KMH || g >= STORM_GUST_KMH) {
            kind = STORM;
        } else if (!isWet(kind) && probability != null && probability >= LIKELY_RAIN_PROBABILITY) {
            kind = RAIN;
        } else if (!isWet(kind) && !FOG.equals(kind) && (w >= STRONG_WIND_KMH || g >= STRONG_GUST_KMH)) {
            kind = WIND;
        }
        return new Result(kind, label(kind, base, probability, precipitation, isDay));
    }

    private static boolean isWet(String kind) {
        return RAIN.equals(kind) || THUNDER.equals(kind) || SNOW.equals(kind) || STORM.equals(kind);
    }

    private static String label(String kind, String base, Integer probability, Double precipitation, Boolean isDay) {
        double mm = precipitation == null ? 0 : precipitation;
        return switch (kind) {
            case STORM -> THUNDER.equals(base) ? "Dông, gió giật rất mạnh" : "Gió rất mạnh, có thể có bão";
            case THUNDER -> "Dông, sấm sét";
            case SNOW -> "Có tuyết";
            case RAIN -> {
                if (mm >= 7.6) yield "Mưa to";
                if (mm >= 2.5) yield "Mưa vừa";
                if (mm > 0) yield "Mưa nhỏ";
                yield probability != null ? "Có thể mưa (" + probability + "%)" : "Có thể mưa";
            }
            case FOG -> "Sương mù";
            case WIND -> "Gió mạnh";
            case CLOUDY -> "Nhiều mây";
            case PARTLY -> Boolean.FALSE.equals(isDay) ? "Có mây" : "Nắng xen mây";
            case CLEAR_NIGHT -> "Trời quang";
            default -> "Nắng";
        };
    }
}
