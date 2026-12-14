package hcmute.edu.vn.backend.service.weather;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static hcmute.edu.vn.backend.service.weather.WeatherClassifier.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

class WeatherClassifierTest {

    @Test
    @DisplayName("TC-ROUTE-018: Phân loại thời tiết theo mã WMO cơ bản")
    void maWmoCoBan() {
        assertEquals(SUNNY, fromWmo(0, 0, 0.0, 5, 5.0, 10.0, true).kind());
        assertEquals(CLEAR_NIGHT, fromWmo(0, 0, 0.0, 5, 5.0, 10.0, false).kind());
        assertEquals(PARTLY, fromWmo(2, 10, 0.0, 40, 8.0, 15.0, true).kind());
        assertEquals(CLOUDY, fromWmo(3, 20, 0.0, 95, 8.0, 15.0, true).kind());
        assertEquals(FOG, fromWmo(45, 0, 0.0, 100, 3.0, 5.0, true).kind());
        assertEquals(RAIN, fromWmo(61, 80, 1.2, 100, 8.0, 15.0, true).kind());
        assertEquals(SNOW, fromWmo(73, 80, 1.0, 100, 8.0, 15.0, true).kind());
        assertEquals(THUNDER, fromWmo(95, 70, 4.0, 100, 15.0, 40.0, true).kind());
    }

    @Test
    @DisplayName("TC-ROUTE-019: Xác suất mưa cao thì hiển thị mưa dù mã là có mây")
    void xacSuatMuaCaoThiHienMuaDuMaLaCoMay() {
        WeatherClassifier.Result r = fromWmo(3, 70, 0.0, 90, 8.0, 15.0, true);
        assertEquals(RAIN, r.kind());
        assertEquals("Có thể mưa (70%)", r.label());
    }

    @Test
    @DisplayName("TC-ROUTE-020: Cảnh báo theo cường độ mưa và gió")
    void cuongDoMuaVaGio() {
        assertEquals("Mưa to", fromWmo(63, 90, 9.0, 100, 10.0, 20.0, true).label());
        assertEquals("Mưa vừa", fromWmo(63, 90, 3.0, 100, 10.0, 20.0, true).label());
        assertEquals(WIND, fromWmo(1, 0, 0.0, 20, 35.0, 50.0, true).kind());
        assertEquals(STORM, fromWmo(63, 90, 12.0, 100, 65.0, 90.0, true).kind());
        assertEquals("Dông, gió giật rất mạnh", fromWmo(95, 90, 12.0, 100, 40.0, 80.0, true).label());
    }

    @Test
    @DisplayName("TC-ROUTE-021: Đọc ký hiệu thời tiết của MET Norway (nguồn dự phòng)")
    void kyHieuMetNorway() {
        assertEquals(RAIN, fromMetSymbol("lightrainshowers_day", 0.3, 80, 10.0, null, null).kind());
        assertEquals(THUNDER, fromMetSymbol("rainandthunder", 3.0, 100, 15.0, null, null).kind());
        assertEquals(CLEAR_NIGHT, fromMetSymbol("clearsky_night", 0.0, 0, 5.0, null, null).kind());
        assertEquals(PARTLY, fromMetSymbol("fair_day", 0.0, 20, 5.0, null, null).kind());
        assertEquals(SNOW, fromMetSymbol("heavysleet", 2.0, 100, 5.0, null, null).kind());
    }

    @Test
    @DisplayName("TC-ROUTE-025: Dữ liệu thời tiết lạ hoặc thiếu (mã WMO không dùng 30 hoặc null, ký hiệu MET rỗng/lạ, số đo null) → không lỗi, suy ra theo độ che phủ mây")
    void duLieuLaHoacThieu() {
        assertEquals(PARTLY, fromWmo(30, null, null, null, null, null, null).kind());
        assertEquals(CLOUDY, fromWmo(null, null, null, 90, null, null, true).kind());
        assertEquals(PARTLY, fromMetSymbol(null, null, null, null, null, null).kind());
        assertEquals(CLOUDY, fromMetSymbol("khong-ro", null, 95, null, null, true).kind());
    }
}
