package hcmute.edu.vn.backend.service;

import hcmute.edu.vn.backend.entity.TripDay;
import java.util.Objects;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.Comparator;
import hcmute.edu.vn.backend.dto.MyTripResponse;
import hcmute.edu.vn.backend.dto.TripNotesRequest;
import hcmute.edu.vn.backend.dto.TripInfoRequest;
import hcmute.edu.vn.backend.dto.TripRequest;
import hcmute.edu.vn.backend.dto.TripSummaryResponse;
import hcmute.edu.vn.backend.entity.*;
import hcmute.edu.vn.backend.repository.*;
import jakarta.transaction.Transactional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
public class TripService {

    @Autowired
    private TripRepository tripRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private TripDayRepository tripDayRepository;

    @Autowired
    private TripDestinationRepository tripDestinationRepository;

    @Autowired
    private TripMemberRepository tripMemberRepository;

    @Autowired
    private FollowRepository followRepository;

    @Autowired
    private TripInvitationService invitationService;

    @Autowired
    private TripAccessService accessService;

    @Autowired
    private TripActivityService activityService;

    @Autowired
    private TripCloneService tripCloneService;

    private static final Set<String> VISIBILITIES =
            Set.of("PUBLIC", "FOLLOWERS", "FRIENDS", "PRIVATE");

    /** Độ dài tối đa của 1 chuyến đi (khớp giới hạn chọn ngày ở frontend). */
    public static final int MAX_TRIP_DAYS = 60;

    // 1. Logic tạo chuyến đi mới (Tích hợp tự động tạo Ngày + Thêm Bạn đồng hành)
    @Transactional
    public Trip createTrip(TripRequest request, String userEmail) throws Exception {
        User owner = userRepository.findByEmail(userEmail)
                .orElseThrow(() -> new Exception("Không tìm thấy người dùng hiện tại"));

        // BUG-3: chỉ có một trong hai ngày thì trước đây bị bỏ qua và sinh 1 ngày mang ngày hôm nay
        if ((request.getStartDate() == null) != (request.getEndDate() == null)) {
            throw new Exception("Vui lòng chọn cả ngày bắt đầu và ngày kết thúc");
        }
        // BUG-4: ngân sách lúc tạo phải theo cùng quy tắc với updateBudget
        if (request.getTotalBudget() != null) {
            if (request.getTotalBudget().signum() < 0) {
                throw new Exception("Ngân sách phải lớn hơn hoặc bằng 0");
            }
            if (request.getTotalBudget().compareTo(MAX_MONEY) > 0) {
                throw new Exception("Ngân sách quá lớn");
            }
        }
        // BUG-5: cột title là VARCHAR(255); trước đây tên dài trả lỗi CSDL thô
        if (request.getTitle() != null && request.getTitle().trim().length() > 255) {
            throw new Exception("Tên chuyến đi dài tối đa 255 ký tự");
        }
        // BUG-9: cột destination là VARCHAR(255); trước đây điểm đến dài rơi xuống lỗi CSDL "Data too long"
        if (request.getDestination() != null && request.getDestination().length() > 255) {
            throw new Exception("Điểm đến dài tối đa 255 ký tự");
        }

        if (request.getStartDate() != null && request.getEndDate() != null) {
            if (request.getEndDate().isBefore(request.getStartDate())) {
                throw new Exception("Ngày kết thúc không được nhỏ hơn ngày bắt đầu");
            }
            if (ChronoUnit.DAYS.between(request.getStartDate(), request.getEndDate()) + 1 > MAX_TRIP_DAYS) {
                throw new Exception("Chuyến đi dài tối đa " + MAX_TRIP_DAYS + " ngày.");
            }
        }

        // Kiểm tra email bạn đồng hành TRƯỚC khi tạo gì cả: email sai định dạng / quá nhiều
        // người thì báo lỗi ngay. Email chưa có tài khoản vẫn hợp lệ (họ sẽ nhận thư mời).
        List<String> inviteEmails = invitationService.prepareEmails(request.getCompanionEmails(), owner);

        Trip trip = new Trip();
        trip.setUser(owner);
        trip.setDestination(request.getDestination());

        String finalTitle = (request.getTitle() != null && !request.getTitle().trim().isEmpty())
                ? request.getTitle().trim()
                : "Chuyến đi đến " + (request.getDestination() != null ? request.getDestination() : "vùng đất mới");
        // Tên tự sinh từ điểm đến dài (gần 255 ký tự) có thể vượt cột title VARCHAR(255): cắt bớt
        if (finalTitle.length() > 255) finalTitle = finalTitle.substring(0, 255).trim();
        trip.setTitle(finalTitle);

        trip.setStartDate(request.getStartDate());
        trip.setEndDate(request.getEndDate());
        trip.setTotalBudget(request.getTotalBudget() != null ? request.getTotalBudget() : BigDecimal.ZERO);

        // visibility là nguồn sự thật duy nhất. Trước đây cờ isPublic từ client có thể
        // làm chuyến đi PRIVATE vẫn bị coi là công khai.
        String visibility = (request.getVisibility() == null || request.getVisibility().isBlank())
                ? "PRIVATE"
                : parseVisibility(request.getVisibility());
        applyVisibility(trip, visibility);

        // QUAN TRỌNG: Khởi tạo danh sách ngay từ đầu để tránh lỗi Null và OrphanRemoval của Hibernate
        trip.setTripDays(new ArrayList<>());
        trip.setMembers(new ArrayList<>());

        // --- BƯỚC A: CHỦ CHUYẾN ĐI LÀ THÀNH VIÊN ĐẦU TIÊN ---
        TripMember ownerMember = new TripMember();
        ownerMember.setTrip(trip);
        ownerMember.setUser(owner);
        ownerMember.setRole("OWNER");
        ownerMember.setStatus("ACCEPTED");
        trip.getMembers().add(ownerMember); // Đưa vào mảng thay vì gọi Repository.save()

        // Bạn đồng hành KHÔNG bị thêm thẳng vào chuyến đi: họ nhận email mời và chỉ trở thành
        // thành viên khi bấm "Tham gia". Vì vậy lúc tạo, chuyến đi mới có 1 thành viên (chủ).
        trip.setMemberCount(1);

        // --- BƯỚC B: TỰ ĐỘNG SINH CÁC NGÀY (TRIP_DAYS) ---
        if (request.getStartDate() != null && request.getEndDate() != null) {
            // Đã kiểm tra ở trên: tối đa MAX_TRIP_DAYS ngày, nên ép về int an toàn (biến đếm cùng kiểu với cận)
            int totalDays = Math.toIntExact(ChronoUnit.DAYS.between(request.getStartDate(), request.getEndDate()) + 1);

            for (int i = 0; i < totalDays; i++) {
                TripDay day = new TripDay();
                day.setTrip(trip);
                day.setDayNumber(i + 1);
                day.setDayDate(request.getStartDate().plusDays(i));
                trip.getTripDays().add(day); // Đưa vào mảng
            }
        } else {
            TripDay defaultDay = new TripDay();
            defaultDay.setTrip(trip);
            defaultDay.setDayNumber(1);
            defaultDay.setDayDate(LocalDate.now());
            trip.getTripDays().add(defaultDay);
        }

        // BƯỚC C: LƯU TOÀN BỘ BẰNG 1 LỆNH DUY NHẤT
        // Nhờ CascadeType.ALL, Hibernate sẽ tự động lặp qua mảng Members và TripDays để INSERT xuống Database
        Trip savedTrip = tripRepository.save(trip);

        // BƯỚC D: TẠO LỜI MỜI + GỬI EMAIL (email chỉ gửi sau khi giao dịch commit thành công)
        invitationService.invite(savedTrip, owner, inviteEmails, "EDITOR");

        return savedTrip;
    }

    // 2. Logic lấy danh sách chuyến đi của "Tôi"
    public List<MyTripResponse> getMyTrips(String userEmail) throws Exception {
        User user = userRepository.findByEmail(userEmail)
                .orElseThrow(() -> new Exception("Không tìm thấy người dùng hiện tại"));

        List<MyTripResponse> trips = tripRepository.findMyTrips(user.getId());
        Map<Long, Integer> places = placeCounts(trips.stream().map(MyTripResponse::getId).toList());
        Map<Long, String> roles = new HashMap<>();
        for (Object[] row : tripMemberRepository.findRolesOfUser(user.getId())) {
            roles.put((Long) row[0], (String) row[1]);
        }
        for (MyTripResponse trip : trips) {
            trip.setPlaceCount(places.getOrDefault(trip.getId(), 0));
            trip.setMyRole(user.getId().equals(trip.getUser().id()) ? "OWNER" : roles.getOrDefault(trip.getId(), "MEMBER"));
        }
        return trips;
    }

    // 3. Lấy chi tiết toàn bộ chuyến đi (Cho phép Chủ sở hữu, Bạn đồng hành hoặc chuyến đi Public/Friends xem)
    public Trip getTripDetails(Long tripId, String userEmail) throws Exception {
        Trip trip = tripRepository.findById(tripId)
                .orElseThrow(() -> new TripAccessException(org.springframework.http.HttpStatus.NOT_FOUND,
                        "Không tìm thấy chuyến đi"));

        User viewer = userRepository.findByEmail(userEmail).orElse(null);
        if (!canView(trip, viewer, relationOf(viewer, trip.getUser()))) {
            throw new TripAccessException(org.springframework.http.HttpStatus.FORBIDDEN,
                    "Bạn không có quyền xem chuyến đi này");
        }
        return trip;
    }

    // 3a. Danh sách chuyến đi của MỘT NGƯỜI (trang cá nhân), chỉ trả những chuyến
    //     mà người xem được phép thấy. viewerEmail = null nghĩa là khách.
    public List<TripSummaryResponse> getUserTrips(String targetUsername, String viewerEmail) throws Exception {
        User target = userRepository.findByUsername(targetUsername)
                .orElseThrow(() -> new Exception("Không tìm thấy người dùng"));

        User viewer = (viewerEmail != null)
                ? userRepository.findByEmail(viewerEmail).orElse(null)
                : null;

        // Tính quan hệ một lần cho cả danh sách thay vì mỗi chuyến đi
        ViewerRelation relation = relationOf(viewer, target);

        List<TripSummaryResponse> trips = tripRepository.findByUser_IdOrderByIdDesc(target.getId()).stream()
                .filter(trip -> canView(trip, viewer, relation))
                .map(this::toSummary)
                .toList();
        Map<Long, Integer> places = placeCounts(trips.stream().map(TripSummaryResponse::getId).toList());
        trips.forEach(trip -> trip.setPlaceCount(places.getOrDefault(trip.getId(), 0)));
        return trips;
    }

    // 3c. Đổi quyền hiển thị (chỉ chủ chuyến đi)
    @Transactional
    public String updateVisibility(Long tripId, String visibility, String userEmail) throws Exception {
        String normalized = parseVisibility(visibility);

        Trip trip = tripRepository.findById(tripId)
                .orElseThrow(() -> new Exception("Không tìm thấy chuyến đi"));

        if (!trip.getUser().getEmail().equalsIgnoreCase(userEmail)) {
            throw new Exception("Chỉ chủ chuyến đi mới có quyền đổi quyền hiển thị");
        }

        applyVisibility(trip, normalized);
        tripRepository.save(trip);
        return normalized;
    }

    // 3b. Cập nhật tổng ngân sách (Chủ chuyến đi hoặc thành viên được phép chỉnh sửa)
    private static final BigDecimal MAX_MONEY = new BigDecimal("1000000000000");

    @Transactional
    public BigDecimal updateBudget(Long tripId, BigDecimal totalBudget, String userEmail) throws Exception {
        if (totalBudget == null || totalBudget.signum() < 0) {
            throw new Exception("Ngân sách phải lớn hơn hoặc bằng 0");
        }
        if (totalBudget.compareTo(MAX_MONEY) > 0) {
            throw new Exception("Ngân sách quá lớn");
        }

        Trip trip = tripRepository.findById(tripId)
                .orElseThrow(() -> new Exception("Không tìm thấy chuyến đi"));

        // Chủ chuyến đi hoặc tripmate được chỉnh sửa (người chỉ xem bị từ chối)
        accessService.requireEdit(trip, userEmail);

        BigDecimal oldBudget = trip.getTotalBudget();
        trip.setTotalBudget(totalBudget);
        tripRepository.save(trip);
        if (oldBudget == null || oldBudget.compareTo(totalBudget) != 0) {
            activityService.logCoalesced(trip, userEmail, TripActivityService.BUDGET_CHANGED, "TRIP", trip.getId(),
                    null, totalBudget.stripTrailingZeros().toPlainString());
        }
        return trip.getTotalBudget();
    }

    // 3c. Sửa tên / điểm đến / ngày đi. Đổi ngày: các ngày giữ nguyên nội dung và được đánh lại ngày;
    //     chuyến dài ra thì thêm ngày trống ở cuối; ngắn lại chỉ khi các ngày bị bỏ không còn địa điểm.
    @Transactional
    public Trip updateTripInfo(Long tripId, TripInfoRequest request, String userEmail) throws Exception {
        if (request == null) throw new Exception("Thiếu thông tin cần sửa");
        Trip trip = accessService.requireEdit(tripId, userEmail);
        List<String> changes = new ArrayList<>();

        if (request.title() != null) {
            String title = request.title().trim();
            if (title.isEmpty()) throw new Exception("Tên chuyến đi không được để trống");
            if (title.length() > 255) throw new Exception("Tên chuyến đi dài tối đa 255 ký tự");
            if (!title.equals(trip.getTitle())) { trip.setTitle(title); changes.add("tên"); }
        }
        if (request.destination() != null) {
            String destination = request.destination().trim();
            if (destination.length() > 255) throw new Exception("Điểm đến dài tối đa 255 ký tự");
            String value = destination.isEmpty() ? null : destination;
            if (!Objects.equals(value, trip.getDestination())) { trip.setDestination(value); changes.add("điểm đến"); }
        }

        LocalDate start = request.startDate(), end = request.endDate();
        if (start != null || end != null) {
            if (start == null || end == null) throw new Exception("Vui lòng chọn cả ngày bắt đầu và ngày kết thúc");
            if (end.isBefore(start)) throw new Exception("Ngày kết thúc không được nhỏ hơn ngày bắt đầu");
            int length = (int) ChronoUnit.DAYS.between(start, end) + 1;
            if (length > MAX_TRIP_DAYS) throw new Exception("Chuyến đi dài tối đa " + MAX_TRIP_DAYS + " ngày.");
            if (!start.equals(trip.getStartDate()) || !end.equals(trip.getEndDate())) {
                resizeDays(trip, start, length);
                trip.setStartDate(start);
                trip.setEndDate(end);
                changes.add("ngày đi");
            }
        }

        Trip saved = tripRepository.save(trip);
        if (!changes.isEmpty()) {
            activityService.log(saved, userEmail, TripActivityService.TRIP_INFO_CHANGED, "TRIP", saved.getId(),
                    saved.getTitle(), String.join(", ", changes));
        }
        return saved;
    }

    /** Đặt lại số ngày của chuyến đi theo độ dài mới (giữ nội dung các ngày còn lại). */
    private void resizeDays(Trip trip, LocalDate start, int length) throws Exception {
        if (trip.getTripDays() == null) trip.setTripDays(new ArrayList<>());
        List<TripDay> days = new ArrayList<>(trip.getTripDays());
        days.sort(Comparator.comparing(TripDay::getDayNumber, Comparator.nullsLast(Integer::compare)));

        List<TripDay> dropped = days.size() > length ? new ArrayList<>(days.subList(length, days.size())) : List.of();
        List<String> busy = dropped.stream()
                .filter(d -> d.getDestinations() != null && !d.getDestinations().isEmpty())
                .map(d -> String.valueOf(d.getDayNumber())).toList();
        if (!busy.isEmpty()) {
            throw new Exception("Ngày " + String.join(", ", busy)
                    + " vẫn còn địa điểm. Hãy chuyển hoặc xóa các địa điểm đó trước khi rút ngắn chuyến đi.");
        }
        trip.getTripDays().removeAll(dropped);

        for (int i = 0; i < length; i++) {
            TripDay day;
            if (i < days.size()) {
                day = days.get(i);
            } else {
                day = new TripDay();
                day.setTrip(trip);
                trip.getTripDays().add(day);
            }
            day.setDayNumber(i + 1);
            day.setDayDate(start.plusDays(i));
        }
    }

    // 3d. Lưu ghi chú + các mục tùy chỉnh (ai sửa được chuyến đi thì sửa được ghi chú)
    @Transactional
    public Trip updateNotes(Long tripId, TripNotesRequest request, String userEmail) throws Exception {
        Trip trip = accessService.requireEdit(tripId, userEmail);
        String notes = request == null ? null : request.notes();
        if (notes != null && notes.length() > 20000) throw new Exception("Ghi chú dài tối đa 20.000 ký tự");
        List<TripNotesRequest.Section> sections =
                request == null || request.sections() == null ? List.of() : request.sections();
        if (sections.size() > 30) throw new Exception("Tối đa 30 mục tùy chỉnh");
        List<Map<String, String>> clean = new ArrayList<>();
        for (TripNotesRequest.Section s : sections) {
            String title = s == null || s.title() == null ? "" : s.title().trim();
            String content = s == null || s.content() == null ? "" : s.content();
            if (title.length() > 200) throw new Exception("Tiêu đề mục dài tối đa 200 ký tự");
            if (content.length() > 10000) throw new Exception("Nội dung mỗi mục dài tối đa 10.000 ký tự");
            Map<String, String> row = new LinkedHashMap<>();
            row.put("title", title);
            row.put("content", content);
            clean.add(row);
        }
        String json = clean.isEmpty() ? null : NOTES_JSON.writeValueAsString(clean);
        String cleanNotes = notes == null || notes.isBlank() ? null : notes;
        boolean changed = !Objects.equals(cleanNotes, trip.getNotes()) || !Objects.equals(json, trip.getNoteSections());
        trip.setNotes(cleanNotes);
        trip.setNoteSections(json);
        Trip saved = tripRepository.save(trip);
        if (changed) {
            activityService.logCoalesced(saved, userEmail, TripActivityService.TRIP_NOTES_CHANGED, "TRIP",
                    saved.getId(), null, null);
        }
        return saved;
    }

    private static final tools.jackson.databind.ObjectMapper NOTES_JSON = new tools.jackson.databind.ObjectMapper();

    // 4. Nhân bản lịch trình: ai XEM được chuyến đi (theo quyền hiển thị) thì được sao chép.
    //    Chuyến đi Riêng tư chỉ chủ và bạn đồng hành sao chép được.
    @Transactional
    public Trip cloneTrip(Long originalTripId, String currentUserEmail) throws Exception {
        User currentUser = userRepository.findByEmail(currentUserEmail)
                .orElseThrow(() -> new Exception("Không tìm thấy người dùng hiện tại"));

        Trip originalTrip = tripRepository.findById(originalTripId)
                .orElseThrow(() -> new Exception("Không tìm thấy chuyến đi gốc để sao chép"));

        if (!canView(originalTrip, currentUser)) {
            throw new Exception("Bạn không có quyền sao chép chuyến đi này");
        }

        Trip saved = tripCloneService.copy(originalTrip, currentUser, null, null);
        return getTripDetails(saved.getId(), currentUserEmail);
    }

    // 5. Xóa chuyến đi (chỉ chủ chuyến đi mới được xóa)
    @Transactional
    public void deleteTrip(Long tripId, String userEmail) throws Exception {
        Trip trip = tripRepository.findById(tripId)
                .orElseThrow(() -> new Exception("Không tìm thấy chuyến đi"));

        if (!trip.getUser().getEmail().equalsIgnoreCase(userEmail)) {
            throw new Exception("Chỉ chủ chuyến đi mới có quyền xóa chuyến đi này");
        }

        tripRepository.delete(trip);
    }
    // ---------------------------------------------------------------------
    // QUYỀN HIỂN THỊ (dùng chung ý nghĩa với bài viết)
    //   PUBLIC    : mọi người
    //   FOLLOWERS : người đang theo dõi chủ chuyến đi
    //   FRIENDS   : hai bên theo dõi lẫn nhau
    //   PRIVATE   : chỉ chủ chuyến đi và các thành viên (bạn đồng hành)
    // ---------------------------------------------------------------------

    private record ViewerRelation(boolean owner, boolean follows, boolean friend) {}

    private String parseVisibility(String visibility) throws Exception {
        String value = visibility == null ? "" : visibility.trim().toUpperCase();
        if (!VISIBILITIES.contains(value)) {
            throw new Exception("Quyền hiển thị không hợp lệ");
        }
        return value;
    }

    private void applyVisibility(Trip trip, String visibility) {
        trip.setVisibility(visibility);
        boolean isPublic = "PUBLIC".equals(visibility);
        trip.setIsPublic(isPublic);
        trip.setPublicStatus(isPublic ? "APPROVED" : "DRAFT");
    }

    private ViewerRelation relationOf(User viewer, User owner) {
        if (viewer == null) {
            return new ViewerRelation(false, false, false);
        }
        if (viewer.getId().equals(owner.getId())) {
            return new ViewerRelation(true, false, false);
        }
        boolean follows = followRepository.existsByFollowerAndFollowed(viewer, owner);
        boolean friend = follows && followRepository.existsByFollowerAndFollowed(owner, viewer);
        return new ViewerRelation(false, follows, friend);
    }

    /** Người xem (null = khách) có được xem chuyến đi này không. Dùng chung cho sao chép và bài viết. */
    public boolean canView(Trip trip, User viewer) {
        return trip != null && canView(trip, viewer, relationOf(viewer, trip.getUser()));
    }

    private boolean canView(Trip trip, User viewer, ViewerRelation relation) {
        if (relation.owner()) return true;

        String visibility = trip.getVisibility() == null ? "PRIVATE" : trip.getVisibility().toUpperCase();
        switch (visibility) {
            case "PUBLIC":
                return true;
            case "FOLLOWERS":
                if (relation.follows()) return true;
                break;
            case "FRIENDS":
                if (relation.friend()) return true;
                break;
            default:
                break;
        }

        // Thành viên của chuyến đi luôn được xem ("Only you & mates")
        return viewer != null
                && tripMemberRepository.existsByTripIdAndUserEmail(trip.getId(), viewer.getEmail());
    }

    private TripSummaryResponse toSummary(Trip trip) {
        TripSummaryResponse dto = new TripSummaryResponse();
        dto.setId(trip.getId());
        dto.setTitle(trip.getTitle());
        dto.setDestination(trip.getDestination());
        dto.setStartDate(trip.getStartDate());
        dto.setEndDate(trip.getEndDate());
        dto.setVisibility(trip.getVisibility());
        dto.setMemberCount(trip.getMemberCount());
        dto.setCoverImageUrl(trip.getCoverImageUrl());
        return dto;
    }

    /** Số địa điểm của từng chuyến đi, đếm bằng một câu SQL (không tải lịch trình). */
    private Map<Long, Integer> placeCounts(List<Long> tripIds) {
        Map<Long, Integer> counts = new HashMap<>();
        if (tripIds.isEmpty()) return counts;
        for (Object[] row : tripDestinationRepository.countByTripIds(tripIds)) {
            counts.put((Long) row[0], ((Number) row[1]).intValue());
        }
        return counts;
    }
}