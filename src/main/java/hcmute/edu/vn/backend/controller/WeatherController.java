package hcmute.edu.vn.backend.controller;

import hcmute.edu.vn.backend.dto.WeatherDtos.PointsRequest;
import hcmute.edu.vn.backend.dto.WeatherDtos.WeatherAt;
import hcmute.edu.vn.backend.i18n.I18n;
import hcmute.edu.vn.backend.service.weather.WeatherService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Thời tiết theo giờ tại các điểm của lịch trình (người dùng đã đăng nhập).
 * POST /api/weather/points  body: { points: [{ key, latitude, longitude, date: "2026-12-01", hour: 15 }] }
 * Trả về { key: WeatherAt }. Nguồn: Open-Meteo (dự phòng MET Norway).
 */
@RestController
@RequestMapping("/api/weather")
@RequiredArgsConstructor
public class WeatherController {

    private final WeatherService weatherService;

    @PostMapping("/points")
    public ResponseEntity<?> points(@RequestBody(required = false) PointsRequest request) {
        return ResponseEntity.ok(localize(weatherService.forPoints(request == null ? null : request.points())));
    }

    /** Nhãn thời tiết ("Nắng xen mây"...) và lý do không có dự báo: dịch theo ngôn ngữ của request. */
    private static Map<String, WeatherAt> localize(Map<String, WeatherAt> result) {
        if (result == null || !I18n.isEnglish()) return result;
        Map<String, WeatherAt> out = new LinkedHashMap<>();
        result.forEach((key, w) -> out.put(key, w == null ? null : new WeatherAt(w.available(),
                I18n.toEnglish(w.reason()), w.kind(), I18n.toEnglish(w.label()), w.date(), w.time(),
                w.temperature(), w.precipitationProbability(), w.precipitation(), w.windSpeed(), w.windGust(),
                w.cloudCover(), w.isDay(), w.source())));
        return out;
    }
}
