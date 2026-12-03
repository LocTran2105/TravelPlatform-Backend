package hcmute.edu.vn.backend.dto;

import lombok.Getter;
import lombok.Setter;

import java.time.LocalDate;

/**
 * Một chuyến đi trong danh sách "Chuyến đi của tôi" (chủ chuyến đi + chuyến mình tham gia).
 * Chỉ đủ để vẽ thẻ: không kéo theo lịch trình, ngân sách, danh sách thành viên.
 */
@Getter
@Setter
public class MyTripResponse extends TripSummaryResponse {

    private Owner user;     // chủ chuyến đi
    private String myRole;  // OWNER, EDITOR, MEMBER, VIEWER

    public record Owner(Long id, String fullName, String username, String avatar) {}

    /** Dùng trong câu JPQL "SELECT new ..." của TripRepository.findMyTrips. */
    public MyTripResponse(Long id, String title, String destination, LocalDate startDate, LocalDate endDate,
                          String visibility, Integer memberCount, String coverImageUrl,
                          Long ownerId, String ownerName, String ownerUsername, String ownerAvatar) {
        setId(id);
        setTitle(title);
        setDestination(destination);
        setStartDate(startDate);
        setEndDate(endDate);
        setVisibility(visibility);
        setMemberCount(memberCount);
        setCoverImageUrl(coverImageUrl);
        this.user = new Owner(ownerId, ownerName, ownerUsername, ownerAvatar);
    }
}
