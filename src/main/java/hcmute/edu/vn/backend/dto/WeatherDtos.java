package hcmute.edu.vn.backend.dto;

import java.time.LocalDate;
import java.util.List;

/** Thời tiết theo giờ tại các điểm trong lịch trình (hiệu ứng trên bản đồ, chế độ Đang đi). */
public final class WeatherDtos {

    private WeatherDtos() {}

    /** Một điểm cần tra: key do client đặt (vd. id điểm đến), ngày + giờ địa phương (0-23). */
    public record PointQuery(String key, Double latitude, Double longitude, LocalDate date, Integer hour) {}

    public record PointsRequest(List<PointQuery> points) {}

    /**
     * kind: STORM, THUNDER, SNOW, RAIN, FOG, WIND, CLOUDY, PARTLY, SUNNY, CLEAR_NIGHT.
     * available = false khi ngày nằm ngoài khoảng dự báo (reason giải thích).
     * precipitationProbability null khi nguồn không có (MET Norway).
     */
    public record WeatherAt(
            boolean available,
            String reason,
            String kind,
            String label,
            LocalDate date,
            String time,
            Double temperature,
            Integer precipitationProbability,
            Double precipitation,
            Double windSpeed,
            Double windGust,
            Integer cloudCover,
            Boolean isDay,
            String source) {

        public static WeatherAt unavailable(LocalDate date, String reason) {
            return new WeatherAt(false, reason, null, null, date, null, null, null, null, null, null, null, null, null);
        }
    }
}
