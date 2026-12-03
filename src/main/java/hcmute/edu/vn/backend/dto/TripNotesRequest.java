package hcmute.edu.vn.backend.dto;

import java.util.List;

/** Ghi chú chung + các mục tùy chỉnh (tiêu đề + nội dung) của chuyến đi. */
public record TripNotesRequest(String notes, List<Section> sections) {
    public record Section(String title, String content) {
    }
}
