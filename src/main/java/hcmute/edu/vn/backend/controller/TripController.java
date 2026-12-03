package hcmute.edu.vn.backend.controller;

import hcmute.edu.vn.backend.config.ApiErrors;
import hcmute.edu.vn.backend.dto.BudgetRequest;
import hcmute.edu.vn.backend.dto.MyTripResponse;
import hcmute.edu.vn.backend.dto.TripRequest;
import hcmute.edu.vn.backend.dto.TripSummaryResponse;
import hcmute.edu.vn.backend.dto.TripVisibilityRequest;
import hcmute.edu.vn.backend.service.TripAccessException;
import hcmute.edu.vn.backend.service.CoverImageService;
import hcmute.edu.vn.backend.service.TripService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import hcmute.edu.vn.backend.entity.Trip;
import java.security.Principal;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/trips")
public class TripController {

    @Autowired
    private TripService tripService;

    @Autowired
    private CoverImageService coverImageService;

    // API 1: Tạo chuyến đi mới
    @PostMapping
    public ResponseEntity<?> createTrip(@RequestBody TripRequest request, Principal principal) {
        try {
            return ResponseEntity.ok(tripService.createTrip(request, principal.getName()));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body("Lỗi: " + ApiErrors.safeMessage(e));
        }
    }

    // API 2: Lấy danh sách chuyến đi của tôi
    @GetMapping("/my-trips")
    public ResponseEntity<?> getMyTrips(Principal principal) {
        try {
            List<MyTripResponse> trips = tripService.getMyTrips(principal.getName());
            coverImageService.applySuggestionsToSummaries(trips);
            return ResponseEntity.ok(trips);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body("Lỗi: " + ApiErrors.safeMessage(e));
        }
    }

    // API 3: Lấy chi tiết chuyến đi
    @GetMapping("/{tripId}")
    public ResponseEntity<?> getTripDetails(@PathVariable Long tripId, Principal principal) {
        try {
            Trip trip = tripService.getTripDetails(tripId, principal.getName());
            coverImageService.applySuggestion(trip);
            return ResponseEntity.ok(trip);
        } catch (hcmute.edu.vn.backend.service.TripAccessException e) {
            return ResponseEntity.status(e.getStatus()).body(e.getMessage());
        } catch (Exception e) {
            return ResponseEntity.badRequest().body("Lỗi: " + ApiErrors.safeMessage(e));
        }
    }

    // API 3b: Cập nhật tổng ngân sách của chuyến đi
    @PatchMapping("/{tripId}/budget")
    public ResponseEntity<?> updateBudget(@PathVariable Long tripId, @RequestBody BudgetRequest request, Principal principal) {
        try {
            return ResponseEntity.ok(tripService.updateBudget(tripId, request.getTotalBudget(), principal.getName()));
        } catch (TripAccessException e) {
            return ResponseEntity.status(e.getStatus()).body(ApiErrors.safeMessage(e));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body("Lỗi: " + ApiErrors.safeMessage(e));
        }
    }

    // API 3b2: Sửa tên / điểm đến / ngày đi
    @PutMapping("/{tripId}")
    public ResponseEntity<?> updateTripInfo(@PathVariable Long tripId,
                                            @RequestBody hcmute.edu.vn.backend.dto.TripInfoRequest request,
                                            Principal principal) {
        try {
            Trip trip = tripService.updateTripInfo(tripId, request, principal.getName());
            return ResponseEntity.ok(Map.of("id", trip.getId(), "title", trip.getTitle()));
        } catch (TripAccessException e) {
            return ResponseEntity.status(e.getStatus()).body(ApiErrors.safeMessage(e));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(ApiErrors.safeMessage(e));
        }
    }

    // API 3b3: Lưu ghi chú + các mục tùy chỉnh
    @PutMapping("/{tripId}/notes")
    public ResponseEntity<?> updateNotes(@PathVariable Long tripId,
                                         @RequestBody hcmute.edu.vn.backend.dto.TripNotesRequest request,
                                         Principal principal) {
        try {
            tripService.updateNotes(tripId, request, principal.getName());
            return ResponseEntity.ok(Map.of("saved", true));
        } catch (TripAccessException e) {
            return ResponseEntity.status(e.getStatus()).body(ApiErrors.safeMessage(e));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(ApiErrors.safeMessage(e));
        }
    }

    // API 3c: Danh sách chuyến đi của một người (trang cá nhân) - có áp dụng quyền hiển thị
    @GetMapping("/user/{username}")
    public ResponseEntity<?> getUserTrips(@PathVariable String username, Principal principal) {
        try {
            String viewerEmail = (principal != null) ? principal.getName() : null;
            List<TripSummaryResponse> trips = tripService.getUserTrips(username, viewerEmail);
            coverImageService.applySuggestionsToSummaries(trips);
            return ResponseEntity.ok(trips);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body("Lỗi: " + ApiErrors.safeMessage(e));
        }
    }

    // API 3d: Đổi quyền hiển thị của chuyến đi (PUBLIC / FOLLOWERS / FRIENDS / PRIVATE)
    @PatchMapping("/{tripId}/visibility")
    public ResponseEntity<?> updateVisibility(@PathVariable Long tripId, @RequestBody TripVisibilityRequest request, Principal principal) {
        try {
            String visibility = tripService.updateVisibility(tripId, request.getVisibility(), principal.getName());
            return ResponseEntity.ok(Map.of("visibility", visibility));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body("Lỗi: " + ApiErrors.safeMessage(e));
        }
    }

    // API 4: NHÂN BẢN (CLONE) LỊCH TRÌNH
    @PostMapping("/{originalTripId}/clone")
    public ResponseEntity<?> cloneTrip(@PathVariable Long originalTripId, Principal principal) {
        try {
            return ResponseEntity.ok(tripService.cloneTrip(originalTripId, principal.getName()));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body("Lỗi: " + ApiErrors.safeMessage(e));
        }
    }

    // API 5: XÓA CHUYẾN ĐI
    @DeleteMapping("/{tripId}")
    public ResponseEntity<?> deleteTrip(@PathVariable Long tripId, Principal principal) {
        try {
            tripService.deleteTrip(tripId, principal.getName());
            return ResponseEntity.ok("Đã xóa chuyến đi");
        } catch (Exception e) {
            return ResponseEntity.badRequest().body("Lỗi: " + ApiErrors.safeMessage(e));
        }
    }
}
