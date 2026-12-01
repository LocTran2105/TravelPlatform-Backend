package hcmute.edu.vn.backend.controller;

import hcmute.edu.vn.backend.config.ApiErrors;
import hcmute.edu.vn.backend.dto.DestinationRequest;
import hcmute.edu.vn.backend.dto.ItineraryOrderRequest;
import hcmute.edu.vn.backend.service.TripAccessException;
import hcmute.edu.vn.backend.service.TripAccessService;
import hcmute.edu.vn.backend.service.TripDestinationService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;

@RestController
@RequestMapping("/api/trips/days") // Base URL trỏ thẳng vào các Day
public class TripDestinationController {

    @Autowired
    private TripDestinationService tripDestinationService;

    @Autowired
    private TripAccessService accessService;

    // API: Thêm điểm đến (Destination) vào một Ngày cụ thể
    @PostMapping("/{dayId}/destinations")
    public ResponseEntity<?> addDestinationToDay(
            @PathVariable Long dayId,
            @RequestBody DestinationRequest request,
            Principal principal) {
        try {
            accessService.requireEditByDay(dayId, principal.getName()); // người chỉ xem không được thêm địa điểm
            return ResponseEntity.ok(tripDestinationService.addDestinationToDay(dayId, request, principal.getName()));
        } catch (TripAccessException e) {
            return ResponseEntity.status(e.getStatus()).body(ApiErrors.safeMessage(e));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body("Lỗi: " + ApiErrors.safeMessage(e));
        }
    }
    public static class UpdateFieldRequest {
        public String field;
        public Object value;
    }
    @PatchMapping("/destinations/{destinationId}")
    public ResponseEntity<?> updateDestinationProperty(@PathVariable Long destinationId, @RequestBody UpdateFieldRequest request, Principal principal) {
        try {
            accessService.requireEditByDestination(destinationId, principal.getName()); // người chỉ xem không được sửa
            tripDestinationService.updateDestinationProperty(destinationId, request.field, request.value, principal.getName());
            return ResponseEntity.ok("Cập nhật thành công!");
        } catch (TripAccessException e) {
            return ResponseEntity.status(e.getStatus()).body(ApiErrors.safeMessage(e));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(ApiErrors.safeMessage(e));
        }
    }
    // API: Lưu thứ tự lịch trình sau khi kéo thả (trong ngày hoặc sang ngày khác)
    @PutMapping("/order")
    public ResponseEntity<?> reorderItinerary(@RequestBody ItineraryOrderRequest request, Principal principal) {
        try {
            tripDestinationService.reorderItinerary(request, principal.getName()); // kiểm quyền chỉnh sửa bên trong
            return ResponseEntity.ok("Đã lưu thứ tự lịch trình!");
        } catch (TripAccessException e) {
            return ResponseEntity.status(e.getStatus()).body(ApiErrors.safeMessage(e));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(ApiErrors.safeMessage(e));
        }
    }

    // API: Xóa một địa điểm khỏi ngày trong lịch trình
    @DeleteMapping("/destinations/{destinationId}")
    public ResponseEntity<?> deleteDestination(@PathVariable Long destinationId, Principal principal) {
        try {
            accessService.requireEditByDestination(destinationId, principal.getName()); // người chỉ xem không được xóa
            tripDestinationService.deleteDestination(destinationId, principal.getName());
            return ResponseEntity.ok("Đã xóa địa điểm khỏi lịch trình!");
        } catch (TripAccessException e) {
            return ResponseEntity.status(e.getStatus()).body(ApiErrors.safeMessage(e));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(ApiErrors.safeMessage(e));
        }
    }
}