
package hcmute.edu.vn.backend.controller;

import hcmute.edu.vn.backend.dto.PlaceRecommendationDTO;
import hcmute.edu.vn.backend.service.RecommendationService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import java.util.List;

@RestController
@RequestMapping("/api/v1/trips")
@RequiredArgsConstructor
public class RecommendationController {

    private final RecommendationService recommendationService;

    @GetMapping("/{tripId}/recommendations/places")
    public ResponseEntity<List<PlaceRecommendationDTO>>
    getPlaceRecommendations(@PathVariable Long tripId, Principal principal) {
        // Chuyến đi không xem được: TripAccessException(404) do GlobalExceptionHandler trả về.
        List<PlaceRecommendationDTO> recommendations = recommendationService.getRecommendationsForTrip(
                tripId, principal != null ? principal.getName() : null);

        return ResponseEntity.ok(recommendations);
    }
}
