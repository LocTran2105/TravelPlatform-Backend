package hcmute.edu.vn.backend.service.itinerary;

import java.util.List;

/**
 * Bài toán xếp lịch một ngày. Điểm i trong {@code stops} là nút i của ma trận;
 * {@code startNode}/{@code endNode} là chỉ số nút của nơi ở (null = không có, đi tự do).
 * {@code strictStart} = true: xuất phát đúng {@code dayStart}, không được lùi sớm hơn (chế độ "Đang đi":
 * dayStart là giờ hiện tại). false: điểm đầu tiên được xuất phát sớm hơn đầu ngày nếu cần (săn mây, giờ hẹn sớm).
 */
public record DayProblem(
        List<Stop> stops,
        Integer startNode,
        Integer endNode,
        int dayStart,
        int dayEnd,
        TravelMatrix matrix,
        boolean strictStart) {

    public DayProblem(List<Stop> stops, Integer startNode, Integer endNode, int dayStart, int dayEnd, TravelMatrix matrix) {
        this(stops, startNode, endNode, dayStart, dayEnd, matrix, false);
    }

    public int size() {
        return stops.size();
    }
}
