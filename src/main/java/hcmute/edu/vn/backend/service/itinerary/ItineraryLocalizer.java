package hcmute.edu.vn.backend.service.itinerary;

import hcmute.edu.vn.backend.dto.ItineraryOptimizationDtos.*;
import hcmute.edu.vn.backend.i18n.I18n;

import java.util.List;

/**
 * Dịch phần chữ do hệ thống sinh trong kết quả tối ưu lộ trình / chế độ "Đang đi" (lý do, cảnh báo, nhãn mục đích,
 * giờ mở cửa, tóm tắt...) theo ngôn ngữ của request. Tên địa điểm, nơi ở do người dùng đặt thì giữ nguyên.
 *
 * Câu vẫn được dựng bằng tiếng Việt trong service; bản tiếng Anh nằm trong resources/i18n/messages_en.txt
 * (mẫu có {0}, {1} khớp được cả câu ghép động). Request tiếng Việt thì trả lại nguyên đối tượng.
 */
public final class ItineraryLocalizer {

    /** Tên điểm xuất phát do hệ thống đặt (không phải tên nơi ở của người dùng). */
    private static final String KIND_CURRENT = "CURRENT";

    private ItineraryLocalizer() {
    }

    public static OptimizationResponse localize(OptimizationResponse response) {
        if (response == null || !I18n.isEnglish()) return response;
        return new OptimizationResponse(response.tripId(), response.signature(), response.transport(),
                response.intensity(), response.googleMaps(), map(response.days(), ItineraryLocalizer::day),
                map(response.moveSuggestions(), ItineraryLocalizer::move));
    }

    public static TodayResponse localize(TodayResponse r) {
        if (r == null || !I18n.isEnglish()) return r;
        return new TodayResponse(r.tripId(), r.status(), tr(r.message()), r.now(), r.simulated(), r.dayId(),
                r.dayNumber(), r.date(), r.daysUntilStart(), anchor(r.origin()), r.end(), r.visitedCount(),
                r.totalCount(), r.visited(), stop(r.next()), r.nextLateMinutes(),
                map(r.remaining(), ItineraryLocalizer::stop), map(r.unplaced(), ItineraryLocalizer::unplaced),
                r.finishAt(), r.overtimeMinutes(), r.missedAppointments(), r.behindSchedule(), replan(r.replan()),
                r.matrixSource(), r.signature(), texts(r.warnings()), r.days());
    }

    private static DayPlan day(DayPlan d) {
        return new DayPlan(d.dayId(), d.dayNumber(), d.date(), d.status(), tr(d.message()), d.changed(), d.start(),
                d.end(), d.departAt(), d.returnAt(), d.sunrise(), d.sunset(), d.matrixSource(), d.currentOrder(),
                d.proposedOrder(), map(d.stops(), ItineraryLocalizer::stop), map(d.unplaced(), ItineraryLocalizer::unplaced),
                d.before(), d.after(), tr(d.summary()), texts(d.warnings()));
    }

    private static PlannedStop stop(PlannedStop s) {
        if (s == null) return null;
        return new PlannedStop(s.destinationId(), s.name(), s.latitude(), s.longitude(), s.previousPosition(),
                s.arrive(), s.start(), s.depart(), s.currentTime(), s.suggestedTime(), s.fixedTime(),
                s.distanceKmFromPrev(), s.travelMinutesFromPrev(), s.waitMinutes(), s.purpose(), tr(s.purposeLabel()),
                tr(s.hours()), s.hoursEstimated(), texts(s.reasons()), texts(s.warnings()));
    }

    private static UnplacedStop unplaced(UnplacedStop u) {
        return new UnplacedStop(u.destinationId(), u.name(), tr(u.reason()));
    }

    private static MoveSuggestion move(MoveSuggestion m) {
        return new MoveSuggestion(m.destinationId(), m.name(), m.fromDayId(), m.fromDayNumber(), m.toDayId(),
                m.toDayNumber(), m.savedKm(), m.savedMinutes(), tr(m.reason()));
    }

    private static Replan replan(Replan r) {
        if (r == null) return null;
        return new Replan(r.proposedOrder(), map(r.stops(), ItineraryLocalizer::stop), r.before(), r.after(),
                r.finishBefore(), r.finishAfter(), r.savedMinutes(), tr(r.summary()), r.times());
    }

    private static Anchor anchor(Anchor a) {
        if (a == null || !KIND_CURRENT.equals(a.kind())) return a;
        return new Anchor(tr(a.name()), a.latitude(), a.longitude(), a.kind());
    }

    private static String tr(String text) {
        return I18n.toEnglish(text);
    }

    private static List<String> texts(List<String> list) {
        return list == null ? null : list.stream().map(I18n::toEnglish).toList();
    }

    private static <T> List<T> map(List<T> list, java.util.function.UnaryOperator<T> fn) {
        return list == null ? null : list.stream().map(fn).toList();
    }
}
