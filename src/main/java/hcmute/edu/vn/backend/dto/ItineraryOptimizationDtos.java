package hcmute.edu.vn.backend.dto;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** DTO của chức năng tối ưu lộ trình. */
public final class ItineraryOptimizationDtos {

    private ItineraryOptimizationDtos() {}

    /**
     * Body của POST /api/trips/{tripId}/itinerary/optimize.
     * dayIds rỗng = cả chuyến. transport: MOTORBIKE/CAR/WALK. intensity: RELAX/BALANCED/PACKED.
     */
    public record OptimizeRequest(List<Long> dayIds, String transport, String intensity) {}

    public record OptimizationResponse(
            Long tripId,
            String signature,
            String transport,
            String intensity,
            boolean googleMaps,
            List<DayPlan> days,
            List<MoveSuggestion> moveSuggestions) {}

    /** Điểm xuất phát/kết thúc của ngày (nơi ở). kind: STAY hoặc ACCOMMODATION (điểm lưu trú cũ trong ngày). */
    public record Anchor(String name, Double latitude, Double longitude, String kind) {}

    public record Totals(double distanceKm, int travelMinutes, int issues) {}

    public record PlannedStop(
            Long destinationId,
            String name,
            Double latitude,
            Double longitude,
            Integer previousPosition,
            String arrive,
            String start,
            String depart,
            String currentTime,
            String suggestedTime,
            boolean fixedTime,
            double distanceKmFromPrev,
            int travelMinutesFromPrev,
            int waitMinutes,
            String purpose,
            String purposeLabel,
            String hours,
            boolean hoursEstimated,
            List<String> reasons,
            List<String> warnings) {}

    /** Điểm không xếp được (chưa có tọa độ): giữ ở cuối ngày. */
    public record UnplacedStop(Long destinationId, String name, String reason) {}

    /**
     * status: OPTIMIZED (có thứ tự tốt hơn), UNCHANGED (thứ tự hiện tại đã hợp lý), SKIPPED (không đủ dữ liệu).
     */
    public record DayPlan(
            Long dayId,
            Integer dayNumber,
            LocalDate date,
            String status,
            String message,
            boolean changed,
            Anchor start,
            Anchor end,
            String departAt,
            String returnAt,
            String sunrise,
            String sunset,
            String matrixSource,
            List<Long> currentOrder,
            List<Long> proposedOrder,
            List<PlannedStop> stops,
            List<UnplacedStop> unplaced,
            Totals before,
            Totals after,
            String summary,
            List<String> warnings) {}

    public record MoveSuggestion(
            Long destinationId,
            String name,
            Long fromDayId,
            Integer fromDayNumber,
            Long toDayId,
            Integer toDayNumber,
            double savedKm,
            int savedMinutes,
            String reason) {}

    /** Body của POST .../optimize/apply. times: giờ đề xuất cho các điểm đang để trống giờ. */
    public record ApplyRequest(String signature, List<ApplyDay> days) {}

    public record ApplyDay(Long dayId, List<Long> destinationIds, Map<Long, String> times) {}

    public record ApplyResponse(int daysUpdated, int timesFilled) {}

    // ====================================================================== chế độ "Đang đi"

    /**
     * Body của POST .../itinerary/today. Tất cả đều tùy chọn:
     * dayId: xem ngày khác hôm nay (xem thử / demo); latitude+longitude: vị trí hiện tại của người dùng;
     * time "HH:mm": giả lập giờ hiện tại (xem thử).
     */
    public record TodayRequest(Long dayId, Double latitude, Double longitude, String time,
                               String transport, String intensity) {}

    public record DayOption(Long dayId, Integer dayNumber, LocalDate date) {}

    public record VisitedStop(Long destinationId, String name, String timeRange) {}

    /**
     * Đề xuất sắp xếp lại các điểm CHƯA đến từ vị trí và giờ hiện tại.
     * proposedOrder: thứ tự đầy đủ của ngày (điểm đã đến giữ ở đầu) để gửi thẳng vào .../optimize/apply;
     * times: giờ đề xuất cho các điểm đang để trống giờ.
     */
    public record Replan(List<Long> proposedOrder, List<PlannedStop> stops, Totals before, Totals after,
                         String finishBefore, String finishAfter, int savedMinutes, String summary,
                         Map<Long, String> times) {}

    /**
     * status: ACTIVE (đang trong ngày đi), DONE (đã đến hết), EMPTY_DAY, BEFORE_TRIP, AFTER_TRIP,
     * NO_DATES (chuyến đi chưa có ngày, cần chọn ngày), NO_DAY (hôm nay không thuộc ngày nào), NO_DAYS, TOO_MANY.
     * nextLateMinutes: dương = trễ so với giờ đã đặt của điểm kế tiếp, âm = sớm; null = điểm đó chưa đặt giờ.
     */
    public record TodayResponse(
            Long tripId,
            String status,
            String message,
            String now,
            boolean simulated,
            Long dayId,
            Integer dayNumber,
            LocalDate date,
            Integer daysUntilStart,
            Anchor origin,
            Anchor end,
            int visitedCount,
            int totalCount,
            List<VisitedStop> visited,
            PlannedStop next,
            Integer nextLateMinutes,
            List<PlannedStop> remaining,
            List<UnplacedStop> unplaced,
            String finishAt,
            int overtimeMinutes,
            int missedAppointments,
            boolean behindSchedule,
            Replan replan,
            String matrixSource,
            String signature,
            List<String> warnings,
            List<DayOption> days) {}
}
