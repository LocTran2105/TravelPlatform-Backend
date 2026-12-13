package hcmute.edu.vn.backend;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/** Toàn bộ ứng dụng khởi động được trên CSDL test (DB_URL_TEST), không cần file .env của máy dev. */
@SpringBootTest
@ActiveProfiles("test")
class BackendApplicationTests {

	@Test
	void contextLoads() {
	}

}
