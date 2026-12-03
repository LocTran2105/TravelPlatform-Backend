package hcmute.edu.vn.backend.controller;

import hcmute.edu.vn.backend.config.ApiErrors;
import hcmute.edu.vn.backend.dto.AdminBusinessApprovalRequest;
import hcmute.edu.vn.backend.dto.AdminBusinessLocationRequest;
import hcmute.edu.vn.backend.dto.AdminBusinessOperatingStatusRequest;
import hcmute.edu.vn.backend.dto.AdminBusinessVisibilityRequest;
import hcmute.edu.vn.backend.dto.AdminReviewRequest;
import hcmute.edu.vn.backend.service.AdminPartnerBusinessService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;

@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminPartnerBusinessController {

    private final AdminPartnerBusinessService businessService;

    @GetMapping("/partner-submissions")
    public ResponseEntity<?> getSubmissions(@RequestParam(defaultValue = "PENDING") String status,
                                            @RequestParam(defaultValue = "0") int page,
                                            @RequestParam(defaultValue = "20") int size) {
        try {
            return ResponseEntity.ok(businessService.getSubmissions(status, page, size));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(ApiErrors.safeMessage(ex));
        }
    }

    @GetMapping("/partner-submissions/{submissionId}")
    public ResponseEntity<?> getSubmission(@PathVariable Long submissionId) {
        try {
            return ResponseEntity.ok(businessService.getSubmission(submissionId));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(ApiErrors.safeMessage(ex));
        }
    }

    /** Searches live Overpass results near the Partner coordinates and persists OSM POIs without linking them. */
    @GetMapping("/partner-submissions/{submissionId}/osm-candidates")
    public ResponseEntity<?> getOsmCandidates(
            @PathVariable Long submissionId,
            @RequestParam(defaultValue = "2000") int radiusMeters,
            Principal principal) {
        try {
            return ResponseEntity.ok(businessService.getOsmCandidates(
                    submissionId, radiusMeters, principal.getName()));
        } catch (IllegalArgumentException | IllegalStateException ex) {
            return ResponseEntity.badRequest().body(ApiErrors.safeMessage(ex));
        }
    }

    /** Approval is rejected unless Admin selects OSM or confirms a Partner coordinate. */
    @PutMapping("/partner-submissions/{submissionId}/approve")
    public ResponseEntity<?> approveSubmission(
            @PathVariable Long submissionId,
            @RequestBody AdminBusinessApprovalRequest request,
            Principal principal) {
        try {
            return ResponseEntity.ok(businessService.approveSubmission(
                    submissionId, request, principal.getName()));
        } catch (IllegalArgumentException | IllegalStateException ex) {
            return ResponseEntity.badRequest().body(ApiErrors.safeMessage(ex));
        }
    }

    @PutMapping("/partner-submissions/{submissionId}/reject")
    public ResponseEntity<?> rejectSubmission(
            @PathVariable Long submissionId,
            @RequestBody AdminReviewRequest request,
            Principal principal) {
        try {
            return ResponseEntity.ok(businessService.rejectSubmission(
                    submissionId, request == null ? null : request.note(), principal.getName()));
        } catch (IllegalArgumentException | IllegalStateException ex) {
            return ResponseEntity.badRequest().body(ApiErrors.safeMessage(ex));
        }
    }

    @GetMapping("/businesses")
    public ResponseEntity<?> getBusinesses(
            @RequestParam(required = false) String verificationStatus,
            @RequestParam(required = false) String publicationStatus,
            @RequestParam(required = false) String businessType,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        try {
            return ResponseEntity.ok(businessService.getBusinesses(
                    verificationStatus, publicationStatus, businessType, keyword, page, size));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.badRequest().body(ApiErrors.safeMessage(ex));
        }
    }

    @PutMapping("/businesses/{businessId}/visibility")
    public ResponseEntity<?> updateVisibility(@PathVariable Long businessId,
                                              @RequestBody AdminBusinessVisibilityRequest request, Principal principal) {
        try {
            return ResponseEntity.ok(businessService.updateVisibility(businessId, request, principal.getName()));
        } catch (IllegalArgumentException | IllegalStateException ex) {
            return ResponseEntity.badRequest().body(ApiErrors.safeMessage(ex));
        }
    }

    @PutMapping("/businesses/{businessId}/operating-status")
    public ResponseEntity<?> updateOperatingStatus(@PathVariable Long businessId,
                                                   @RequestBody AdminBusinessOperatingStatusRequest request, Principal principal) {
        try {
            return ResponseEntity.ok(businessService.updateOperatingStatus(businessId, request, principal.getName()));
        } catch (IllegalArgumentException | IllegalStateException ex) {
            return ResponseEntity.badRequest().body(ApiErrors.safeMessage(ex));
        }
    }

    @PutMapping("/businesses/{businessId}/location")
    public ResponseEntity<?> updateLocation(@PathVariable Long businessId,
                                            @RequestBody AdminBusinessLocationRequest request, Principal principal) {
        try {
            return ResponseEntity.ok(businessService.updateLocation(businessId, request, principal.getName()));
        } catch (IllegalArgumentException | IllegalStateException ex) {
            return ResponseEntity.badRequest().body(ApiErrors.safeMessage(ex));
        }
    }
}
