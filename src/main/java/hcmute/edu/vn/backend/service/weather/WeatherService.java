package hcmute.edu.vn.backend.service.weather;

import hcmute.edu.vn.backend.dto.WeatherDtos.PointQuery;
import hcmute.edu.vn.backend.dto.WeatherDtos.WeatherAt;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Dự báo thời tiết theo giờ cho các điểm trong lịch trình.
 *
 * Nguồn chính: Open-Meteo (tổng hợp mô hình số của ECMWF, DWD ICON, NOAA GFS, JMA... chọn mô hình tốt nhất
 * cho từng vị trí; 16 ngày, có xác suất mưa; miễn phí, không cần key, ghi nguồn CC BY 4.0).
 * Dự phòng: MET Norway Locationforecast (khoảng 9 ngày, không có xác suất mưa) khi Open-Meteo lỗi
 * hoặc hết hạn mức miễn phí theo IP.
 *
 * Cache 1 giờ theo ô tọa độ ~1 km (làm tròn 2 chữ số thập phân), nên nhiều người xem cùng khu vực chỉ tốn 1 lần gọi.
 */
@Slf4j
@Service
public class WeatherService {

    public static final ZoneId VN_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    public static final String SOURCE_OPEN_METEO = "Open-Meteo";
    public static final String SOURCE_MET_NORWAY = "MET Norway";

    private static final int MAX_POINTS = 80;
    private static final int MAX_LOCATIONS = 40;
    private static final int OPEN_METEO_CHUNK = 20;
    private static final int FORECAST_DAYS = 16;
    private static final Duration CACHE_TTL = Duration.ofHours(1);
    private static final Duration OPEN_METEO_COOLDOWN = Duration.ofMinutes(30);
    private static final int MAX_CACHE_ENTRIES = 2000;
    private static final String OPEN_METEO_HOURLY =
            "weather_code,temperature_2m,precipitation_probability,precipitation,cloud_cover,wind_speed_10m,wind_gusts_10m,is_day";

    /** Số liệu một giờ (giờ địa phương Việt Nam). */
    record Hour(Integer code, String symbol, Double temperature, Integer probability, Double precipitation,
                Integer cloudCover, Double wind, Double gust, Boolean isDay) { }

    record Series(TreeMap<LocalDateTime, Hour> hours, String source, Instant expiresAt) { }

    private final JsonMapper jsonMapper;
    private final HttpClient httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final Map<String, Series> cache = new ConcurrentHashMap<>();
    private volatile Instant openMeteoBlockedUntil = Instant.EPOCH;

    @Value("${weather.open-meteo.url:https://api.open-meteo.com/v1/forecast}")
    private String openMeteoUrl;

    @Value("${weather.met-norway.url:https://api.met.no/weatherapi/locationforecast/2.0/compact}")
    private String metNorwayUrl;

    /** MET Norway bắt buộc User-Agent định danh ứng dụng: dùng chung cấu hình với OSM. */
    @Value("${osm.user-agent:TravelPlatform-HCMUTE/1.0}")
    private String userAgent;

    public WeatherService(JsonMapper jsonMapper) {
        this.jsonMapper = jsonMapper;
    }

    // ------------------------------------------------------------------ API

    /** Thời tiết cho từng điểm (giữ thứ tự, key do client đặt). */
    public Map<String, WeatherAt> forPoints(List<PointQuery> points) {
        Map<String, WeatherAt> result = new LinkedHashMap<>();
        if (points == null || points.isEmpty()) return result;
        LocalDate today = LocalDate.now(VN_ZONE);

        List<PointQuery> valid = new ArrayList<>();
        Set<String> locations = new LinkedHashSet<>();
        for (PointQuery p : points) {
            if (valid.size() >= MAX_POINTS) break;
            if (p == null || p.key() == null || p.latitude() == null || p.longitude() == null || p.date() == null
                    || Math.abs(p.latitude()) > 90 || Math.abs(p.longitude()) > 180) continue;
            long ahead = ChronoUnit.DAYS.between(today, p.date());
            if (ahead < -1) {
                result.put(p.key(), WeatherAt.unavailable(p.date(), "Ngày đã qua, không còn dữ liệu dự báo."));
                continue;
            }
            if (ahead >= FORECAST_DAYS) {
                result.put(p.key(), WeatherAt.unavailable(p.date(),
                        "Chưa có dự báo: chỉ dự báo được " + FORECAST_DAYS + " ngày tới (còn " + ahead + " ngày)."));
                continue;
            }
            String loc = locationKey(p.latitude(), p.longitude());
            if (!locations.contains(loc) && locations.size() >= MAX_LOCATIONS) continue;
            locations.add(loc);
            valid.add(p);
        }

        Map<String, Series> series = loadSeries(locations);
        for (PointQuery p : valid) {
            Series s = series.get(locationKey(p.latitude(), p.longitude()));
            result.put(p.key(), s == null
                    ? WeatherAt.unavailable(p.date(), "Không tải được dữ liệu thời tiết lúc này.")
                    : at(s, p.date(), p.hour() == null ? 12 : Math.max(0, Math.min(23, p.hour()))));
        }
        return result;
    }

    // ------------------------------------------------------------------ tra cứu

    private WeatherAt at(Series s, LocalDate date, int hour) {
        LocalDateTime wanted = date.atTime(hour, 0);
        // MET Norway: sau ~2 ngày chỉ còn mốc 6 giờ -> lấy mốc gần nhất trong vòng 3 giờ
        Map.Entry<LocalDateTime, Hour> floor = s.hours().floorEntry(wanted);
        Map.Entry<LocalDateTime, Hour> ceil = s.hours().ceilingEntry(wanted);
        Map.Entry<LocalDateTime, Hour> pick = floor;
        if (pick == null || (ceil != null && Duration.between(pick.getKey(), wanted).abs()
                .compareTo(Duration.between(wanted, ceil.getKey()).abs()) > 0)) pick = ceil;
        if (pick == null || Duration.between(pick.getKey(), wanted).abs().toHours() > 3) {
            return WeatherAt.unavailable(date, "Nguồn " + s.source() + " chưa có dự báo cho giờ này.");
        }
        Hour h = pick.getValue();
        WeatherClassifier.Result r = h.symbol() != null
                ? WeatherClassifier.fromMetSymbol(h.symbol(), h.precipitation(), h.cloudCover(), h.wind(), h.gust(), h.isDay())
                : WeatherClassifier.fromWmo(h.code(), h.probability(), h.precipitation(), h.cloudCover(), h.wind(), h.gust(), h.isDay());
        return new WeatherAt(true, null, r.kind(), r.label(), date,
                String.format(Locale.ROOT, "%02d:00", pick.getKey().getHour()),
                round1(h.temperature()), h.probability(), round1(h.precipitation()), round1(h.wind()), round1(h.gust()),
                h.cloudCover(), h.isDay(), s.source());
    }

    // ------------------------------------------------------------------ tải dữ liệu

    private Map<String, Series> loadSeries(Set<String> locations) {
        Map<String, Series> out = new LinkedHashMap<>();
        List<String> missing = new ArrayList<>();
        Instant now = Instant.now();
        for (String loc : locations) {
            Series cached = cache.get(loc);
            if (cached != null && cached.expiresAt().isAfter(now)) out.put(loc, cached);
            else missing.add(loc);
        }
        if (missing.isEmpty()) return out;

        if (now.isAfter(openMeteoBlockedUntil)) {
            for (int i = 0; i < missing.size(); i += OPEN_METEO_CHUNK) {
                List<String> chunk = missing.subList(i, Math.min(missing.size(), i + OPEN_METEO_CHUNK));
                try {
                    out.putAll(fetchOpenMeteo(chunk));
                } catch (Exception ex) {
                    log.warn("Open-Meteo lỗi, chuyển sang MET Norway: {}", ex.getMessage());
                    break;
                }
            }
        }
        for (String loc : missing) {
            if (out.containsKey(loc)) continue;
            try {
                Series s = fetchMetNorway(loc);
                if (s != null) out.put(loc, s);
            } catch (Exception ex) {
                log.warn("MET Norway lỗi tại {}: {}", loc, ex.getMessage());
            }
        }
        if (cache.size() > MAX_CACHE_ENTRIES) cache.clear();
        for (String loc : missing) if (out.containsKey(loc)) cache.put(loc, out.get(loc));
        return out;
    }

    private Map<String, Series> fetchOpenMeteo(List<String> locs) throws Exception {
        StringBuilder lats = new StringBuilder();
        StringBuilder lngs = new StringBuilder();
        for (String loc : locs) {
            String[] parts = loc.split(",");
            if (!lats.isEmpty()) { lats.append(','); lngs.append(','); }
            lats.append(parts[0]);
            lngs.append(parts[1]);
        }
        String url = openMeteoUrl + "?latitude=" + lats + "&longitude=" + lngs + "&hourly=" + OPEN_METEO_HOURLY
                + "&timezone=Asia%2FHo_Chi_Minh&forecast_days=" + FORECAST_DAYS + "&past_days=1&wind_speed_unit=kmh";
        HttpResponse<String> res = httpClient.send(HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(10)).header("User-Agent", userAgent).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        JsonNode root = jsonMapper.readTree(res.body());
        if (res.statusCode() != 200 || root.path("error").asBoolean(false)) {
            String reason = root.path("reason").asString("HTTP " + res.statusCode());
            if (res.statusCode() == 429 || reason.toLowerCase(Locale.ROOT).contains("limit")) {
                openMeteoBlockedUntil = Instant.now().plus(OPEN_METEO_COOLDOWN);
            }
            throw new IllegalStateException(reason);
        }

        List<JsonNode> nodes = new ArrayList<>();
        if (root.isArray()) root.forEach(nodes::add);
        else nodes.add(root);
        Map<String, Series> out = new LinkedHashMap<>();
        Instant expires = Instant.now().plus(CACHE_TTL);
        for (int i = 0; i < nodes.size() && i < locs.size(); i++) {
            JsonNode hourly = nodes.get(i).path("hourly");
            JsonNode times = hourly.path("time");
            TreeMap<LocalDateTime, Hour> hours = new TreeMap<>();
            for (int k = 0; k < times.size(); k++) {
                hours.put(LocalDateTime.parse(times.get(k).asString()), new Hour(
                        intAt(hourly, "weather_code", k), null,
                        numAt(hourly, "temperature_2m", k), intAt(hourly, "precipitation_probability", k),
                        numAt(hourly, "precipitation", k), intAt(hourly, "cloud_cover", k),
                        numAt(hourly, "wind_speed_10m", k), numAt(hourly, "wind_gusts_10m", k),
                        boolAt(hourly, "is_day", k)));
            }
            if (!hours.isEmpty()) out.put(locs.get(i), new Series(hours, SOURCE_OPEN_METEO, expires));
        }
        return out;
    }

    private Series fetchMetNorway(String loc) throws Exception {
        String[] parts = loc.split(",");
        String url = metNorwayUrl + "?lat=" + parts[0] + "&lon=" + parts[1];
        HttpResponse<String> res = httpClient.send(HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(10)).header("User-Agent", userAgent).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        if (res.statusCode() != 200) throw new IllegalStateException("HTTP " + res.statusCode());
        JsonNode series = jsonMapper.readTree(res.body()).path("properties").path("timeseries");
        TreeMap<LocalDateTime, Hour> hours = new TreeMap<>();
        for (JsonNode t : series) {
            LocalDateTime local = OffsetDateTime.parse(t.path("time").asString()).atZoneSameInstant(VN_ZONE).toLocalDateTime();
            JsonNode details = t.path("data").path("instant").path("details");
            JsonNode next = t.path("data").path("next_1_hours");
            if (next.isMissingNode() || next.isNull()) next = t.path("data").path("next_6_hours");
            String symbol = next.path("summary").path("symbol_code").asString(null);
            Double precip = numOrNull(next.path("details").path("precipitation_amount"));
            Double windMs = numOrNull(details.path("wind_speed"));
            Double cloud = numOrNull(details.path("cloud_area_fraction"));
            hours.put(local, new Hour(null, symbol, numOrNull(details.path("air_temperature")), null, precip,
                    cloud == null ? null : (int) Math.round(cloud), windMs == null ? null : windMs * 3.6, null,
                    symbol == null ? null : !symbol.endsWith("_night")));
        }
        return hours.isEmpty() ? null : new Series(hours, SOURCE_MET_NORWAY, Instant.now().plus(CACHE_TTL));
    }

    // ------------------------------------------------------------------ tiện ích

    static String locationKey(double lat, double lng) {
        return String.format(Locale.ROOT, "%.2f,%.2f", lat, lng);
    }

    private static Double numAt(JsonNode hourly, String field, int i) {
        return numOrNull(hourly.path(field).path(i));
    }

    private static Integer intAt(JsonNode hourly, String field, int i) {
        Double v = numAt(hourly, field, i);
        return v == null ? null : (int) Math.round(v);
    }

    private static Boolean boolAt(JsonNode hourly, String field, int i) {
        Double v = numAt(hourly, field, i);
        return v == null ? null : v >= 0.5;
    }

    private static Double numOrNull(JsonNode node) {
        return node == null || node.isMissingNode() || node.isNull() || !node.isNumber() ? null : node.asDouble();
    }

    private static Double round1(Double v) {
        return v == null ? null : Math.round(v * 10.0) / 10.0;
    }
}
