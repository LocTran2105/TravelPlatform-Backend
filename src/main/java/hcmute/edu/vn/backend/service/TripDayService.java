package hcmute.edu.vn.backend.service;

import hcmute.edu.vn.backend.entity.Trip;
import hcmute.edu.vn.backend.entity.TripDay;
import hcmute.edu.vn.backend.repository.TripDayRepository;
import hcmute.edu.vn.backend.repository.TripRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

@Service
public class TripDayService {
    @Autowired
    private TripDayRepository tripDayRepository;

    @Autowired
    private TripRepository tripRepository;

    @Autowired
    private TripAccessService accessService;

    @Autowired
    private TripActivityService activityService;

    @Transactional(rollbackFor = Exception.class)
    public TripDay addDayToTrip(Long tripId, Integer dayNumber, LocalDate dayDate, String userEmail) throws Exception {
        Trip trip = tripRepository.findById(tripId)
                .orElseThrow(() -> new Exception("Không tìm thấy chuyến đi"));

        // Chủ chuyến đi hoặc tripmate được chỉnh sửa (người chỉ xem bị từ chối)
        accessService.requireEdit(trip, userEmail);

        // BUG-2: trước đây lưu thẳng dayNumber/dayDate từ client: trùng số ngày, vượt 60 ngày,
        // ngày null và ngày kết thúc của chuyến đi không được cập nhật.
        List<TripDay> days = trip.getTripDays() == null ? new ArrayList<>() : trip.getTripDays();
        int next = days.size() + 1;
        if (next > TripService.MAX_TRIP_DAYS) {
            throw new Exception("Chuyến đi dài tối đa " + TripService.MAX_TRIP_DAYS + " ngày.");
        }
        if (dayNumber != null && dayNumber != next) {
            throw new Exception("Chỉ thêm được ngày kế tiếp (Ngày " + next + ")");
        }
        LocalDate lastDate = days.stream()
                .map(TripDay::getDayDate)
                .filter(Objects::nonNull)
                .max(Comparator.naturalOrder())
                .orElse(trip.getEndDate());
        LocalDate expectedDate = lastDate != null ? lastDate.plusDays(1)
                : (trip.getStartDate() != null ? trip.getStartDate().plusDays(next - 1L) : null);
        if (dayDate != null && expectedDate != null && !dayDate.equals(expectedDate)) {
            throw new Exception("Ngày mới phải là " + expectedDate + " (ngay sau ngày cuối của chuyến đi)");
        }
        LocalDate finalDate = dayDate != null ? dayDate : expectedDate;

        TripDay tripDay = new TripDay();
        tripDay.setTrip(trip);
        tripDay.setDayNumber(next);
        tripDay.setDayDate(finalDate);

        TripDay saved = tripDayRepository.save(tripDay);
        days.add(saved);
        if (finalDate != null) {
            if (trip.getStartDate() == null) trip.setStartDate(finalDate);
            trip.setEndDate(finalDate);
        }
        tripRepository.save(trip);
        activityService.log(trip, userEmail, TripActivityService.DAY_ADDED, "DAY", saved.getId(),
                "Day " + next, finalDate != null ? finalDate.toString() : null);
        return saved;
    }
}