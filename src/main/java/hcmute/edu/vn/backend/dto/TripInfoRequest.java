package hcmute.edu.vn.backend.dto;

import java.time.LocalDate;

/** Sửa thông tin chung của chuyến đi: tên, điểm đến, ngày đi (null = giữ nguyên). */
public record TripInfoRequest(String title, String destination, LocalDate startDate, LocalDate endDate) {
}
