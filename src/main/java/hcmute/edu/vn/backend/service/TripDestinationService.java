package hcmute.edu.vn.backend.service;

import hcmute.edu.vn.backend.dto.DestinationRequest;
import hcmute.edu.vn.backend.dto.ItineraryOrderRequest;
import hcmute.edu.vn.backend.entity.Place;
import hcmute.edu.vn.backend.entity.Trip;
import hcmute.edu.vn.backend.entity.TripDay;
import hcmute.edu.vn.backend.entity.TripDestination;
import hcmute.edu.vn.backend.repository.PlaceRepository; // Thêm repo này
import hcmute.edu.vn.backend.repository.TripDayRepository;
import hcmute.edu.vn.backend.repository.TripDestinationRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.Objects;

@Service
public class TripDestinationService {
    @Autowired
    private TripDestinationRepository tripDestinationRepository;

    @Autowired
    private TripDayRepository tripDayRepository;

    @Autowired
    private TripAccessService accessService;

    @Autowired
    private TripActivityService activityService;

    @Autowired
    private PlaceRepository placeRepository; // Inject thêm PlaceRepository

    @Transactional(rollbackFor = Exception.class)
    public TripDestination addDestinationToDay(Long dayId, DestinationRequest request, String userEmail) throws Exception {
        if (request == null) {
            throw new Exception("Dữ liệu địa điểm không hợp lệ");
        }
        // Cùng quy tắc với khi sửa (updateDestinationProperty): chữ hoa và gạch dưới, tối đa 30 ký tự (cột VARCHAR(30))
        String requestedType = request.getItemType();
        if (requestedType != null && !requestedType.isBlank()
                && !requestedType.trim().toUpperCase(Locale.ROOT).matches("[A-Z_]{1,30}")) {
            throw new Exception("Loại địa điểm không hợp lệ");
        }

        TripDay tripDay = tripDayRepository.findById(dayId)
                .orElseThrow(() -> new Exception("Không tìm thấy ngày của chuyến đi"));

        // Chủ chuyến đi hoặc tripmate được chỉnh sửa (người chỉ xem bị từ chối)
        accessService.requireEdit(tripDay.getTrip(), userEmail);

        Place place = null;

        if (request.getPlaceId() != null) {
            place = placeRepository.findById(request.getPlaceId())
                    .orElseThrow(() ->
                            new Exception("Không tìm thấy địa điểm đề xuất")
                    );

            if (place.getName() == null || place.getName().isBlank()) {
                throw new Exception("Địa điểm không có tên hợp lệ");
            }
            // Place PARTNER chỉ được thêm khi Business đang công khai (đã duyệt, xuất bản, mở cửa).
            // Chặn việc gửi placeId của địa điểm đối tác bị ẩn/từ chối/đóng cửa.
            if ("PARTNER".equalsIgnoreCase(place.getProvider())
                    && placeRepository.countPublicPartnerPlace(place.getId()) == 0) {
                throw new Exception("Địa điểm đối tác này hiện không còn công khai nên không thể thêm vào lịch trình");
            }
        } else if (request.getPlaceName() == null
                || request.getPlaceName().isBlank()) {
            throw new Exception("Tên địa điểm không được để trống");
        }

        if ((request.getLatitude() == null)
                != (request.getLongitude() == null)) {
            throw new Exception(
                    "Latitude và longitude phải được nhập cùng nhau"
            );
        }

        if (request.getLatitude() != null) {
            double lat = request.getLatitude();
            double lon = request.getLongitude();

            if (lat < -90 || lat > 90 || lon < -180 || lon > 180) {
                throw new Exception("Tọa độ địa điểm không hợp lệ");
            }
        }

        boolean customPin = Boolean.TRUE.equals(request.getCustomPin());
        if (customPin) {
            if (request.getPlaceId() != null) {
                throw new Exception("Điểm tự ghim không gắn với địa điểm có sẵn trong hệ thống");
            }
            if (request.getLatitude() == null) {
                throw new Exception("Điểm tự ghim cần có vị trí trên bản đồ");
            }
            if (request.getPlaceName().trim().length() > MAX_PIN_NAME_LENGTH) {
                throw new Exception("Tên điểm ghim tối đa " + MAX_PIN_NAME_LENGTH + " ký tự");
            }
        }
        // BUG-9: cột place_name là VARCHAR(255); trước đây tên tự nhập dài rơi xuống lỗi CSDL "Data too long"
        if (place == null && request.getPlaceName().trim().length() > MAX_PLACE_NAME_LENGTH) {
            throw new Exception("Tên địa điểm dài tối đa " + MAX_PLACE_NAME_LENGTH + " ký tự");
        }

        if (request.getOrderIndex() != null && request.getOrderIndex() < 0) {
            throw new Exception("Thứ tự địa điểm không hợp lệ");
        }

        if (request.getStartTime() != null
                && request.getEndTime() != null
                && !request.getEndTime().isAfter(request.getStartTime())) {
            throw new Exception("Giờ kết thúc phải sau giờ bắt đầu");
        }

        TripDestination dest = new TripDestination();
        dest.setTripDay(tripDay);
        dest.setPlace(place);
        dest.setCustomPin(customPin);

        if (place != null) {
            // Place là nguồn dữ liệu chính thức khi thêm từ Recommendation.
            dest.setPlaceName(place.getName());
            dest.setLatitude(place.getLatitude());
            dest.setLongitude(place.getLongitude());

            String placeType = place.getPlaceType();

            dest.setItemType(
                    placeType == null || placeType.isBlank()
                            ? "ATTRACTION"
                            : placeType.trim().toUpperCase(Locale.ROOT)
            );

            dest.setNote(
                    request.getNote() != null && !request.getNote().isBlank()
                            ? request.getNote().trim()
                            : place.getAddress()
            );

            // Ưu tiên chi phí tham khảo đã lưu trong Place.
            dest.setEstimatedCost(
                    place.getEstimatedCostMin() != null
                            ? place.getEstimatedCostMin()
                            : request.getEstimatedCost()
            );

        } else {
            // Vẫn hỗ trợ địa điểm tự nhập không thuộc bảng places.
            dest.setPlaceName(request.getPlaceName().trim());

            dest.setLatitude(
                    request.getLatitude() == null
                            ? null
                            : BigDecimal.valueOf(request.getLatitude())
            );

            dest.setLongitude(
                    request.getLongitude() == null
                            ? null
                            : BigDecimal.valueOf(request.getLongitude())
            );

            String itemType = request.getItemType();

            dest.setItemType(
                    itemType == null || itemType.isBlank()
                            ? "ATTRACTION"
                            : itemType.trim().toUpperCase(Locale.ROOT)
            );

            dest.setNote(request.getNote());
            dest.setEstimatedCost(request.getEstimatedCost());
        }

        BigDecimal cost = dest.getEstimatedCost();

        if (cost != null
                && (cost.signum() < 0 || cost.compareTo(MAX_MONEY) > 0)) {
            throw new Exception("Chi phí ước tính không hợp lệ");
        }

        int nextOrder = tripDestinationRepository
                .findByTripDay_IdOrderByOrderIndexAsc(dayId)
                .size();

        dest.setOrderIndex(
                request.getOrderIndex() != null
                        ? request.getOrderIndex()
                        : nextOrder
        );

        dest.setStartTime(request.getStartTime());
        dest.setEndTime(request.getEndTime());
        dest.setIsVisited(Boolean.TRUE.equals(request.getIsVisited()));

        dest.setTimeRange(request.getTimeRange());
        dest.setCost(request.getCost());

        TripDestination saved = tripDestinationRepository.save(dest);
        activityService.log(tripDay.getTrip(), userEmail, TripActivityService.DESTINATION_ADDED,
                "DESTINATION", saved.getId(), saved.getPlaceName(), "Day " + tripDay.getDayNumber());
        return saved;
    }


    private static final BigDecimal MAX_MONEY = new BigDecimal("1000000000000");
    private static final int MAX_PIN_NAME_LENGTH = 120;
    private static final int MAX_PLACE_NAME_LENGTH = 255;

    private static void requireCustomPin(TripDestination dest) throws Exception {
        if (!Boolean.TRUE.equals(dest.getCustomPin())) {
            throw new Exception("Chỉ sửa được tên và vị trí của điểm tự ghim");
        }
    }

    private static BigDecimal parseCoordinate(Object raw, double limit) throws Exception {
        try {
            double value = Double.parseDouble(String.valueOf(raw));
            if (!Double.isFinite(value) || value < -limit || value > limit) throw new NumberFormatException();
            return BigDecimal.valueOf(value).setScale(7, java.math.RoundingMode.HALF_UP);
        } catch (NumberFormatException e) {
            throw new Exception("Tọa độ không hợp lệ");
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void updateDestinationProperty(Long destinationId, String field, Object value, String userEmail) throws Exception {
        TripDestination dest = tripDestinationRepository.findById(destinationId)
                .orElseThrow(() -> new Exception("Không tìm thấy địa điểm trong lịch trình"));

        Trip trip = dest.getTripDay().getTrip();
        // Chủ chuyến đi hoặc tripmate được chỉnh sửa (người chỉ xem bị từ chối)
        accessService.requireEdit(trip, userEmail);

        // Ghi lại giá trị cũ để chỉ ghi lịch sử khi có thay đổi thật
        // (ô ghi chú gửi lên mỗi lần rời ô nhập, kể cả khi chưa sửa gì)
        String action = null;
        String detail = null;
        boolean changed = false;
        boolean coalesce = true;

        switch (field) {
            case "note": {
                String newNote = value != null ? value.toString() : null;
                changed = !Objects.equals(blankToNull(dest.getNote()), blankToNull(newNote));
                dest.setNote(newNote);
                action = TripActivityService.DESTINATION_NOTE_CHANGED;
                break;
            }
            case "isVisited": {
                boolean newVisited = Boolean.parseBoolean(String.valueOf(value));
                changed = !Objects.equals(dest.getIsVisited(), newVisited);
                dest.setIsVisited(newVisited);
                action = newVisited ? TripActivityService.DESTINATION_VISITED : TripActivityService.DESTINATION_UNVISITED;
                coalesce = false;
                break;
            }
            case "time": { // Giờ ghé thăm dạng "08:00 - 10:00" (ô giờ trong TripDetail)
                String newTime = validateTimeRange(value != null ? value.toString() : null);
                changed = !Objects.equals(blankToNull(dest.getTimeRange()), blankToNull(newTime));
                dest.setTimeRange(newTime);
                action = TripActivityService.DESTINATION_TIME_CHANGED;
                detail = blankToNull(newTime);
                break;
            }
            case "cost": { // Cũ
                String newCost = value != null ? value.toString() : null;
                changed = !Objects.equals(blankToNull(dest.getCost()), blankToNull(newCost));
                dest.setCost(newCost);
                action = TripActivityService.DESTINATION_COST_CHANGED;
                detail = blankToNull(newCost);
                break;
            }
            case "estimatedCost": {
                BigDecimal newCost = parseMoney(value);
                changed = dest.getEstimatedCost() == null || dest.getEstimatedCost().compareTo(newCost) != 0;
                dest.setEstimatedCost(newCost);
                action = TripActivityService.DESTINATION_COST_CHANGED;
                detail = newCost.stripTrailingZeros().toPlainString();
                break;
            }
            // --- LOGIC MỚI CHO CÁC TRƯỜNG THỜI GIAN/LOẠI ---
            case "startTime": {
                LocalTime newStart = parseTime(value);
                if (newStart != null && dest.getEndTime() != null && !dest.getEndTime().isAfter(newStart)) {
                    throw new Exception("Giờ kết thúc phải sau giờ bắt đầu");
                }
                changed = !Objects.equals(dest.getStartTime(), newStart);
                dest.setStartTime(newStart);
                action = TripActivityService.DESTINATION_TIME_CHANGED;
                detail = formatTimeSlot(dest.getStartTime(), dest.getEndTime());
                break;
            }
            case "endTime": {
                LocalTime newEnd = parseTime(value);
                if (newEnd != null && dest.getStartTime() != null && !newEnd.isAfter(dest.getStartTime())) {
                    throw new Exception("Giờ kết thúc phải sau giờ bắt đầu");
                }
                changed = !Objects.equals(dest.getEndTime(), newEnd);
                dest.setEndTime(newEnd);
                action = TripActivityService.DESTINATION_TIME_CHANGED;
                detail = formatTimeSlot(dest.getStartTime(), dest.getEndTime());
                break;
            }
            case "itemType": {
                String type = value == null || value.toString().isBlank()
                        ? "ATTRACTION" : value.toString().trim().toUpperCase(Locale.ROOT);
                if (!type.matches("[A-Z_]{1,30}")) throw new Exception("Loại địa điểm không hợp lệ");
                dest.setItemType(type);
                break;
            }
            // --- Điểm tự ghim: sửa tên / vị trí (điểm có sẵn lấy tên + tọa độ từ places, không sửa tay) ---
            case "placeName": {
                requireCustomPin(dest);
                String name = value == null ? "" : value.toString().trim();
                if (name.isEmpty()) throw new Exception("Tên địa điểm không được để trống");
                if (name.length() > MAX_PIN_NAME_LENGTH) {
                    throw new Exception("Tên điểm ghim tối đa " + MAX_PIN_NAME_LENGTH + " ký tự");
                }
                changed = !name.equals(dest.getPlaceName());
                dest.setPlaceName(name);
                break;
            }
            case "location": {
                requireCustomPin(dest);
                if (!(value instanceof java.util.Map<?, ?> location)) throw new Exception("Vị trí không hợp lệ");
                BigDecimal lat = parseCoordinate(location.get("latitude"), 90);
                BigDecimal lng = parseCoordinate(location.get("longitude"), 180);
                changed = dest.getLatitude() == null || dest.getLatitude().compareTo(lat) != 0
                        || dest.getLongitude() == null || dest.getLongitude().compareTo(lng) != 0;
                dest.setLatitude(lat);
                dest.setLongitude(lng);
                break;
            }
            // ------------------------------------------------
            default:
                throw new Exception("Trường cần cập nhật không hợp lệ");
        }

        tripDestinationRepository.save(dest);

        if (changed && action != null) {
            if (coalesce) {
                activityService.logCoalesced(trip, userEmail, action, "DESTINATION", dest.getId(), dest.getPlaceName(), detail);
            } else {
                activityService.log(trip, userEmail, action, "DESTINATION", dest.getId(), dest.getPlaceName(), detail);
            }
        }
    }

    /**
     * Xóa một địa điểm khỏi lịch trình (chủ chuyến đi hoặc tripmate; người chỉ xem bị từ chối).
     * Chỉ xóa dòng trip_destinations: Place gốc trong bảng places được giữ nguyên, khoản chi đã gắn
     * vẫn còn vì FK expenses.trip_destination_id là ON DELETE SET NULL.
     */
    @Transactional(rollbackFor = Exception.class)
    public void deleteDestination(Long destinationId, String userEmail) throws Exception {
        TripDestination dest = tripDestinationRepository.findById(destinationId)
                .orElseThrow(() -> new Exception("Không tìm thấy địa điểm trong lịch trình"));

        TripDay tripDay = dest.getTripDay();
        Trip trip = tripDay.getTrip();
        accessService.requireEdit(trip, userEmail);

        // TripDay.destinations có cascade ALL: gỡ khỏi collection để Hibernate không lưu lại khi flush.
        if (tripDay.getDestinations() != null) {
            tripDay.getDestinations().remove(dest);
        }
        tripDestinationRepository.delete(dest);

        // Ghi lịch sử thao tác (cùng giao dịch: xóa thất bại thì không có dòng log)
        activityService.log(trip, userEmail, TripActivityService.DESTINATION_REMOVED,
                "DESTINATION", destinationId, dest.getPlaceName(), "Day " + tripDay.getDayNumber());
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    /** "08:00 - 10:00", "08:00" hoặc null nếu chưa có giờ nào. */
    private static String formatTimeSlot(LocalTime start, LocalTime end) {
        if (start == null && end == null) return null;
        if (start != null && end != null) return start + " - " + end;
        return String.valueOf(start != null ? start : end);
    }

    private BigDecimal parseMoney(Object value) throws Exception {
        if (value == null || value.toString().isBlank()) return BigDecimal.ZERO;
        BigDecimal amount;
        try {
            amount = new BigDecimal(value.toString().trim());
        } catch (NumberFormatException e) {
            throw new Exception("Số tiền không hợp lệ");
        }
        if (amount.signum() < 0) throw new Exception("Số tiền không được âm");
        if (amount.compareTo(MAX_MONEY) > 0) throw new Exception("Số tiền quá lớn");
        return amount;
    }

    // Hàm phụ trợ parse chuỗi giờ (vd: "14:30") sang LocalTime
    private LocalTime parseTime(Object value) throws Exception {
        if (value == null || value.toString().isBlank()) return null;
        try {
            return LocalTime.parse(value.toString().trim());
        } catch (DateTimeParseException e) {
            throw new Exception("Định dạng giờ không hợp lệ (Cần HH:mm)");
        }
    }

    /**
     * Sắp xếp lại lịch trình sau khi kéo thả: đổi thứ tự trong một ngày và/hoặc chuyển địa điểm sang ngày khác.
     * Mọi ngày và địa điểm phải thuộc CÙNG một chuyến đi mà người dùng có quyền chỉnh sửa.
     * Địa điểm đang ở ngày được gửi nhưng không có trong danh sách (vd. vừa được người khác thêm)
     * được giữ lại và xếp cuối ngày, không bị mất.
     */
    @Transactional(rollbackFor = Exception.class)
    public void reorderItinerary(ItineraryOrderRequest request, String userEmail) throws Exception {
        if (request == null || request.days() == null || request.days().isEmpty()) {
            throw new Exception("Thiếu thứ tự lịch trình cần lưu");
        }
        if (request.days().size() > TripService.MAX_TRIP_DAYS) {
            throw new Exception("Quá nhiều ngày trong một lần sắp xếp");
        }

        // 1. Nạp các ngày và kiểm tra cùng chuyến đi + quyền chỉnh sửa.
        Map<Long, TripDay> days = new HashMap<>();
        Trip trip = null;
        for (ItineraryOrderRequest.DayOrder order : request.days()) {
            if (order == null || order.dayId() == null) throw new Exception("Thiếu ID ngày");
            TripDay day = tripDayRepository.findById(order.dayId())
                    .orElseThrow(() -> new Exception("Không tìm thấy ngày trong lịch trình"));
            if (trip == null) {
                trip = day.getTrip();
                accessService.requireEdit(trip, userEmail);
            } else if (!Objects.equals(trip.getId(), day.getTrip().getId())) {
                throw new Exception("Các ngày không thuộc cùng một chuyến đi");
            }
            days.put(day.getId(), day);
        }

        // 2. Gán ngày + thứ tự mới cho từng địa điểm được gửi lên.
        Set<Long> seen = new HashSet<>();
        List<String> movedLabels = new ArrayList<>();
        TripDay lastTargetDay = null;
        for (ItineraryOrderRequest.DayOrder order : request.days()) {
            TripDay targetDay = days.get(order.dayId());
            List<Long> ids = order.destinationIds() == null ? List.of() : order.destinationIds();
            int index = 0;
            for (Long destinationId : ids) {
                if (destinationId == null || !seen.add(destinationId)) {
                    throw new Exception("Danh sách địa điểm bị trùng hoặc không hợp lệ");
                }
                TripDestination dest = tripDestinationRepository.findById(destinationId)
                        .orElseThrow(() -> new Exception("Không tìm thấy địa điểm trong lịch trình"));
                TripDay currentDay = dest.getTripDay();
                if (!Objects.equals(currentDay.getTrip().getId(), trip.getId())) {
                    throw new Exception("Địa điểm không thuộc chuyến đi này");
                }
                if (!Objects.equals(currentDay.getId(), targetDay.getId())) {
                    if (currentDay.getDestinations() != null) currentDay.getDestinations().remove(dest);
                    if (targetDay.getDestinations() != null) targetDay.getDestinations().add(dest);
                    dest.setTripDay(targetDay);
                    movedLabels.add(dest.getPlaceName());
                    lastTargetDay = targetDay;
                }
                dest.setOrderIndex(index++);
            }
        }

        // 3. Địa điểm còn lại trong các ngày được gửi nhưng không có trong danh sách -> xếp cuối, giữ thứ tự cũ.
        for (ItineraryOrderRequest.DayOrder order : request.days()) {
            TripDay day = days.get(order.dayId());
            if (day.getDestinations() == null) continue;
            int next = order.destinationIds() == null ? 0 : order.destinationIds().size();
            List<TripDestination> leftovers = new ArrayList<>();
            for (TripDestination dest : day.getDestinations()) {
                if (!seen.contains(dest.getId())) leftovers.add(dest);
            }
            leftovers.sort(Comparator.comparing(TripDestination::getOrderIndex,
                    Comparator.nullsLast(Comparator.naturalOrder())));
            for (TripDestination dest : leftovers) dest.setOrderIndex(next++);
        }

        tripDestinationRepository.flush();

        // 4. Lịch sử thao tác.
        if (movedLabels.size() == 1 && lastTargetDay != null) {
            activityService.log(trip, userEmail, TripActivityService.DESTINATION_MOVED,
                    "DESTINATION", null, movedLabels.get(0), "Day " + lastTargetDay.getDayNumber());
        } else if (!movedLabels.isEmpty()) {
            activityService.logCoalesced(trip, userEmail, TripActivityService.ITINERARY_REORDERED,
                    "TRIP", trip.getId(), null, movedLabels.size() + " địa điểm");
        } else {
            TripDay only = days.get(request.days().get(0).dayId());
            activityService.logCoalesced(trip, userEmail, TripActivityService.ITINERARY_REORDERED,
                    "DAY", only.getId(), null, "Day " + only.getDayNumber());
        }
    }

    private static final java.util.regex.Pattern TIME_RANGE_INPUT =
            java.util.regex.Pattern.compile("^(\\d{1,2}):(\\d{2})(?:\\s*-\\s*(\\d{1,2}):(\\d{2}))?$");

    /** Kiểm tra ô giờ "HH:mm" hoặc "HH:mm - HH:mm" (giờ hợp lệ, kết thúc sau bắt đầu). Trống -> null. */
    static String validateTimeRange(String raw) throws Exception {
        if (raw == null || raw.isBlank()) return null;
        String value = raw.trim();
        java.util.regex.Matcher m = TIME_RANGE_INPUT.matcher(value);
        if (!m.matches()) throw new Exception("Giờ không hợp lệ (dạng 08:00 hoặc 08:00 - 10:00)");
        int start = clockMinutes(m.group(1), m.group(2));
        if (m.group(3) != null) {
            int end = clockMinutes(m.group(3), m.group(4));
            if (end <= start) throw new Exception("Giờ kết thúc phải sau giờ bắt đầu");
        }
        return value;
    }

    private static int clockMinutes(String h, String m) throws Exception {
        int hour = Integer.parseInt(h), minute = Integer.parseInt(m);
        if (hour > 23 || minute > 59) throw new Exception("Giờ không hợp lệ");
        return hour * 60 + minute;
    }
}
