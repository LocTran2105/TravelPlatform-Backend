package hcmute.edu.vn.backend.controller;

import hcmute.edu.vn.backend.dto.ItineraryOptimizationDtos.TodayRequest;
import hcmute.edu.vn.backend.service.itinerary.ItineraryOptimizationService;
import hcmute.edu.vn.backend.service.itinerary.ItineraryLocalizer;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;

/**
 * Chế độ "Đang đi" (thành viên chuyến đi): điểm kế tiếp, giờ đến dự kiến, đề xuất sắp xếp lại phần còn lại.
 * POST /api/trips/{tripId}/itinerary/today  body: { dayId?, latitude?, longitude?, time?, transport?, intensity? }
 * Áp dụng đề xuất dùng lại POST /api/trips/{tripId}/itinerary/optimize/apply.
 * Lỗi quyền / dữ liệu do GlobalExceptionHandler trả về đúng mã HTTP.
 */
@RestController
@RequestMapping("/api/trips/{tripId}/itinerary/today")
@RequiredArgsConstructor
public class TodayItineraryController {

    private final ItineraryOptimizationService optimizationService;

    @PostMapping
    public ResponseEntity<?> today(@PathVariable Long tripId,
                                   @RequestBody(required = false) TodayRequest request,
                                   Principal principal) {
        return ResponseEntity.ok(ItineraryLocalizer.localize(optimizationService.today(tripId, request, principal.getName())));
    }
}
