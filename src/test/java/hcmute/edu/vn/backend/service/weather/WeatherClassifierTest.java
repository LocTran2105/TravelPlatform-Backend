package hcmute.edu.vn.backend.service.weather;

import org.junit.jupiter.api.Test;

import static hcmute.edu.vn.backend.service.weather.WeatherClassifier.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

class WeatherClassifierTest {

    @Test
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
    void xacSuatMuaCaoThiHienMuaDuMaLaCoMay() {
        WeatherClassifier.Result r = fromWmo(3, 70, 0.0, 90, 8.0, 15.0, true);
        assertEquals(RAIN, r.kind());
        assertEquals("Có thể mưa (70%)", r.label());
    }

    @Test
    void cuongDoMuaVaGio() {
        assertEquals("Mưa to", fromWmo(63, 90, 9.0, 100, 10.0, 20.0, true).label());
        assertEquals("Mưa vừa", fromWmo(63, 90, 3.0, 100, 10.0, 20.0, true).label());
        assertEquals(WIND, fromWmo(1, 0, 0.0, 20, 35.0, 50.0, true).kind());
        assertEquals(STORM, fromWmo(63, 90, 12.0, 100, 65.0, 90.0, true).kind());
        assertEquals("Dông, gió giật rất mạnh", fromWmo(95, 90, 12.0, 100, 40.0, 80.0, true).label());
    }

    @Test
    void kyHieuMetNorway() {
        assertEquals(RAIN, fromMetSymbol("lightrainshowers_day", 0.3, 80, 10.0, null, null).kind());
        assertEquals(THUNDER, fromMetSymbol("rainandthunder", 3.0, 100, 15.0, null, null).kind());
        assertEquals(CLEAR_NIGHT, fromMetSymbol("clearsky_night", 0.0, 0, 5.0, null, null).kind());
        assertEquals(PARTLY, fromMetSymbol("fair_day", 0.0, 20, 5.0, null, null).kind());
        assertEquals(SNOW, fromMetSymbol("heavysleet", 2.0, 100, 5.0, null, null).kind());
    }
}
