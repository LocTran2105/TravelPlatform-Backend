package hcmute.edu.vn.backend.controller;

import hcmute.edu.vn.backend.dto.WeatherDtos.PointsRequest;
import hcmute.edu.vn.backend.service.weather.WeatherService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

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
        return ResponseEntity.ok(weatherService.forPoints(request == null ? null : request.points()));
    }
}
