package hcmute.edu.vn.backend.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DemoAccountPolicyTest {

    @Test
    void emailExampleComLaDemo() {
        DemoAccountPolicy policy = new DemoAccountPolicy("example.com");
        assertTrue(policy.isDemoEmail("dlcf01@example.com"));
        assertTrue(policy.isDemoEmail("DLCF01@Example.COM "));
        assertTrue(policy.isDemoEmail("a@partner.example.com"));
    }

    @Test
    void emailThatKhongPhaiDemo() {
        DemoAccountPolicy policy = new DemoAccountPolicy("example.com");
        assertFalse(policy.isDemoEmail("ban@gmail.com"));
        assertFalse(policy.isDemoEmail("a@notexample.com"));
        assertFalse(policy.isDemoEmail("example.com@gmail.com"));
        assertFalse(policy.isDemoEmail(null));
        assertFalse(policy.isDemoEmail("khong-co-a-cong"));
    }

    @Test
    void nhieuTenMienVaDeTrong() {
        DemoAccountPolicy policy = new DemoAccountPolicy(" example.com, @demo.vn ");
        assertTrue(policy.isDemoEmail("x@demo.vn"));
        assertFalse(new DemoAccountPolicy("").isDemoEmail("x@example.com"));
    }
}
