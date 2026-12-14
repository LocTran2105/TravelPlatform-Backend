# Mẫu GitHub Issue cho BUG-2 … BUG-17

Cách dùng cho mỗi lỗi:

1. Mở **New issue** ở repo **TravelPlatform-Backend** (cả 8 lỗi đều thuộc backend) và chọn mẫu *Báo cáo lỗi*.
2. Dán dòng **Tiêu đề** vào ô tiêu đề, rồi dán toàn bộ phần **Nội dung** (từ dòng `**Mã TC:**` đến hết) vào ô mô tả.
3. Gắn Labels, Type = Bug, Assignee và Project `TravelPlatform - Bug tracker` giống issue #1.
4. Kéo thả các tệp ở mục **Đính kèm** vào cuối phần *Minh chứng*.
5. Ghi số issue vừa tạo vào cột **Issue GitHub** của sheet *Lỗi*.

Nhãn có thể còn thiếu (issue #1 mới dùng `bug`, `module:auth`, `severity:major`, `priority:P1`):
`module:trip`, `module:itin`, `module:mod`, `severity:minor`, `priority:P2`, `priority:P3`.

> Issue #1: phần nội dung ghi “Major / P2” nhưng nhãn là `priority:P1`, còn sheet *Lỗi* ghi P1. Nên sửa nội dung thành “Major / P1”.

---

## BUG-2 · Backend

**Tiêu đề:** `[ITIN] API thêm ngày không kiểm tra số ngày: trùng số ngày, vượt 60 ngày, thiếu ngày (dayDate)`

**Labels:** `bug` `module:itin` `severity:major` `priority:P2`

**Đính kèm:** `test-evidence/unit/TripDayServiceTest-before-fix.txt`

**Nội dung:**

**Mã TC:** TC-ITIN-011, TC-ITIN-012, TC-ITIN-013
**Mức độ / Ưu tiên:** Major / P2
**Môi trường:** Local – nhánh main – Postman, JUnit 5 + Mockito
**Các bước tái hiện:**

1. Có chuyến đi 3 ngày (10–12/01/2027). Gọi `POST /api/trips/{tripId}/days?dayNumber=2`, tức số ngày đã tồn tại.
2. Có chuyến đi 60 ngày. Gọi `POST /api/trips/{tripId}/days?dayNumber=61`.
3. Gọi `POST /api/trips/{tripId}/days?dayNumber=4`, không truyền `dayDate`.

**Kết quả thực tế:**

- (1) Thêm được một “Ngày 2” thứ hai, khiến lịch trình có hai ngày trùng số.
- (2) Thêm được ngày thứ 61, vượt giới hạn 60 ngày của chuyến đi.
- (3) Ngày mới được lưu với `dayDate = null`, và ngày kết thúc của chuyến đi không được cập nhật.

Test đơn vị `TripDayServiceTest` chạy trước khi sửa: 3/6 ca fail.
**Kết quả mong đợi:**

- (1) Trả 400 “Chỉ thêm được ngày kế tiếp (Ngày 4)”.
- (2) Trả 400 “Chuyến đi dài tối đa 60 ngày.”.
- (3) Ngày mới tự lấy ngày kế tiếp (13/01/2027), và ngày kết thúc của chuyến đi được kéo dài theo.

**Minh chứng:** log test trước khi sửa (đính kèm).
**Phân tích sơ bộ:** `TripDayService.addDayToTrip` lưu thẳng `dayNumber` và `dayDate` do client gửi, mà không đối chiếu với các ngày đã có và với giới hạn `TripService.MAX_TRIP_DAYS`.

---

## BUG-3 · Backend

**Tiêu đề:** `[TRIP] Tạo chuyến đi chỉ có ngày bắt đầu vẫn thành công và sinh 1 ngày sai`

**Labels:** `bug` `module:trip` `severity:minor` `priority:P3`

**Đính kèm:** `test-evidence/unit/TripServiceTest-before-fix.txt`

**Nội dung:**

**Mã TC:** TC-TRIP-013
**Mức độ / Ưu tiên:** Minor / P3
**Môi trường:** Local – nhánh main – Postman, JUnit 5 + Mockito
**Các bước tái hiện:**

1. Đăng nhập user_a.
2. Gọi `POST /api/trips` với body `{"title":"Chỉ ngày đi","destination":"Huế","startDate":"2027-01-10"}`, không gửi `endDate`.

**Kết quả thực tế:** Chuyến đi vẫn được tạo: phần ngày bị bỏ qua và hệ thống sinh 1 ngày mang ngày hôm nay. Test `TripServiceTest.onlyStartDate_isRejected` fail trước khi sửa.
**Kết quả mong đợi:** Trả 400 “Vui lòng chọn cả ngày bắt đầu và ngày kết thúc”, không tạo chuyến đi.
**Minh chứng:** log test trước khi sửa (đính kèm).
**Phân tích sơ bộ:** `TripService.createTrip` chỉ xử lý ngày khi có đủ cả hai ngày; nếu chỉ có một ngày thì rơi vào nhánh mặc định.

---

## BUG-4 · Backend

**Tiêu đề:** `[TRIP] Tạo chuyến đi không kiểm tra ngân sách: chấp nhận số âm và số vượt giới hạn`

**Labels:** `bug` `module:trip` `severity:minor` `priority:P3`

**Đính kèm:** `test-evidence/unit/TripServiceTest-before-fix.txt`

**Nội dung:**

**Mã TC:** TC-TRIP-014, TC-TRIP-015
**Mức độ / Ưu tiên:** Minor / P3
**Môi trường:** Local – nhánh main – Postman, JUnit 5 + Mockito
**Các bước tái hiện:**

1. Gọi `POST /api/trips` với `"totalBudget": -1` (kèm title, destination, startDate 2027-01-10, endDate 2027-01-11).
2. Lặp lại với `"totalBudget": 1000000000001`.

**Kết quả thực tế:** Cả hai chuyến đi đều được tạo với ngân sách không hợp lệ. Hai test `negativeBudget_isRejected` và `hugeBudget_isRejected` fail trước khi sửa.
**Kết quả mong đợi:** (1) Trả 400 “Ngân sách phải lớn hơn hoặc bằng 0”. (2) Trả 400 “Ngân sách quá lớn”. Trong cả hai trường hợp, không tạo chuyến đi.
**Minh chứng:** log test trước khi sửa (đính kèm).
**Phân tích sơ bộ:** Quy tắc ngân sách chỉ có ở `updateBudget`, còn `createTrip` không kiểm tra.

---

## BUG-5 · Backend

**Tiêu đề:** `[TRIP] Tên chuyến đi 256 ký tự không bị chặn ở tầng nghiệp vụ, rơi xuống lỗi CSDL`

**Labels:** `bug` `module:trip` `severity:minor` `priority:P3`

**Đính kèm:** `test-evidence/unit/TripServiceTest-before-fix.txt`

**Nội dung:**

**Mã TC:** TC-TRIP-016
**Mức độ / Ưu tiên:** Minor / P3
**Môi trường:** Local – nhánh main – Postman, JUnit 5 + Mockito
**Các bước tái hiện:**

1. Gọi `POST /api/trips` với `title` dài 256 ký tự (kèm destination và ngày hợp lệ).

**Kết quả thực tế:** Tầng nghiệp vụ không chặn yêu cầu (test `title256_isRejected` fail trước khi sửa). Câu lệnh INSERT vào cột `title VARCHAR(255)` bị CSDL từ chối; người dùng chỉ nhận thông báo chung “Có lỗi xảy ra. Vui lòng thử lại sau.”, còn server ghi log ERROR kèm stack trace.
**Kết quả mong đợi:** Trả 400 “Tên chuyến đi dài tối đa 255 ký tự”, không gọi tới CSDL.
**Minh chứng:** log test trước khi sửa (đính kèm).
**Phân tích sơ bộ:** `createTrip` không kiểm tra độ dài trước khi lưu.

---

## BUG-6 · Backend

**Tiêu đề:** `[MOD] Lỗi phân quyền kiểm duyệt bị che thành “Có lỗi xảy ra” thay vì báo đúng lý do`

**Labels:** `bug` `module:mod` `severity:major` `priority:P2`

**Đính kèm:** `test-evidence/api/run1/run.log` (lỗi số 13), `test-evidence/unit/BUG6-BUG7-before-fix.txt`

**Nội dung:**

**Mã TC:** TC-MOD-040
**Mức độ / Ưu tiên:** Major / P2
**Môi trường:** Local – nhánh main – Postman/Newman
**Các bước tái hiện:**

1. Đăng nhập mod_1 (kiểm duyệt viên).
2. Gọi `POST /api/moderation/targets/POST/{P3}/hide` với body `{"reason":"Spam"}`, trong đó P3 là bài viết của kiểm duyệt viên mod_2.

**Kết quả thực tế:** Thao tác bị chặn, nhưng phản hồi chỉ là “Có lỗi xảy ra. Vui lòng thử lại sau.”. Newman báo: `expected 'Có lỗi xảy ra. Vui lòng thử lại sau.' to include 'Chỉ quản trị viên mới được kiểm duyệt nội dung của…'`.
**Kết quả mong đợi:** Trả 403 với thông báo “Chỉ quản trị viên mới được kiểm duyệt nội dung của kiểm duyệt viên khác.”, và bài P3 vẫn hiển thị.
**Minh chứng:** log Newman lần chạy 1 và log test `ApiErrorsTest` trước khi sửa (đính kèm).
**Phân tích sơ bộ:** `ApiErrors.isBusinessError` không coi `AccessDeniedException` là lỗi nghiệp vụ, nên thông báo viết cho người dùng bị thay bằng câu chung.

---

## BUG-7 · Backend

**Tiêu đề:** `[MOD] Phản hồi Ẩn / Bỏ qua vẫn trả báo cáo ở trạng thái PENDING`

**Labels:** `bug` `module:mod` `severity:minor` `priority:P3`

**Đính kèm:** `test-evidence/api/run1/run.log` (lỗi số 11, 12), `test-evidence/unit/BUG6-BUG7-before-fix.txt`

**Nội dung:**

**Mã TC:** TC-MOD-027, TC-MOD-038
**Mức độ / Ưu tiên:** Minor / P3
**Môi trường:** Local – nhánh main – Postman/Newman, Spring Boot Test + MySQL
**Các bước tái hiện:**

1. user_b và user_c báo cáo bài P1. user_b báo cáo bình luận C1.
2. mod_1 gọi `POST /api/moderation/targets/POST/{P1}/hide` với body `{"reason":"Spam quảng cáo"}`.
3. mod_1 gọi `POST /api/moderation/targets/POST_COMMENT/{C1}/dismiss`.

**Kết quả thực tế:** Nội dung được ẩn hoặc bỏ qua đúng, nhưng danh sách `reports` trong phản hồi vẫn ở trạng thái PENDING. Newman báo `expected 'PENDING' to deeply equal 'RESOLVED'` (bước 2) và `expected 'PENDING' to deeply equal 'REJECTED'` (bước 3).
**Kết quả mong đợi:** Ngay trong phản hồi, báo cáo của P1 là RESOLVED và báo cáo của C1 là REJECTED.
**Minh chứng:** log Newman lần chạy 1 và log integration test trước khi sửa (đính kèm).
**Phân tích sơ bộ:** `ContentReportRepository.closePending` là câu UPDATE hàng loạt (`@Modifying`) nhưng không xóa bộ nhớ đệm JPA. Lần đọc tiếp theo trong cùng giao dịch vẫn lấy bản PENDING cũ. Hướng sửa: `@Modifying(flushAutomatically = true, clearAutomatically = true)`.

---

## BUG-8 · Backend

**Tiêu đề:** `[ITIN] itemType dài hơn 30 ký tự hoặc sai định dạng không được kiểm tra, rơi xuống lỗi CSDL “Data too long”`

**Labels:** `bug` `module:itin` `severity:minor` `priority:P3`

**Đính kèm:** `test-evidence/nfr/zap-run1/summary.md`, `test-evidence/nfr/zap-run1/zap-report.zip` (GitHub không nhận tệp .html), `test-evidence/unit/BUG8-before-fix.txt`

**Nội dung:**

**Mã TC:** TC-NFR-003 (phát hiện khi quét OWASP ZAP), TC-ITIN-049 (test hồi quy)
**Mức độ / Ưu tiên:** Minor / P3
**Môi trường:** Local – nhánh main – OWASP ZAP 2.17.1, Postman, JUnit 5 + Mockito
**Các bước tái hiện:**

1. Đăng nhập user_a, có chuyến đi với một ngày `{dayId}`.
2. Gọi `POST /api/trips/days/{dayId}/destinations` với body `{"placeName":"Loại sai","latitude":11.94,"longitude":108.45,"itemType":"thishouldnotexistandhopefullyitwillnot"}` (38 ký tự, giá trị ZAP gửi). Có thể thử thêm `../../etc/passwd` và `<script>`.

**Kết quả thực tế:** Tầng nghiệp vụ không kiểm tra `itemType`, nên câu lệnh INSERT bị CSDL từ chối (`Data truncation: Data too long for column 'item_type'`). Server ghi log ERROR kèm stack trace; client chỉ nhận 400 “Lỗi: Có lỗi xảy ra. Vui lòng thử lại sau.” (không lộ SQL ra phản hồi). Phản hồi thay đổi theo giá trị gửi lên, nên ZAP gắn cảnh báo Path Traversal (High). Đối chiếu thủ công cho thấy đó là false positive, vì backend không đọc tệp nào theo tham số này. Test `invalidItemType_isRejected` chạy trước khi sửa: 4/4 ca fail.
**Kết quả mong đợi:** Trả 400 “Loại địa điểm không hợp lệ” (chỉ nhận chữ hoa/thường và dấu `_`, tối đa 30 ký tự), không gọi tới CSDL. Giá trị đúng 30 ký tự vẫn được chấp nhận.
**Minh chứng:** báo cáo ZAP lần quét 1 và log test trước khi sửa (đính kèm).
**Phân tích sơ bộ:** `TripDestinationService.addDestinationToDay` chỉ chuẩn hóa chữ hoa cho `itemType`, không kiểm tra định dạng và độ dài, trong khi cột là `VARCHAR(30)`.

---

## BUG-9 · Backend — đã sửa ngày 11/12/2026 (bình luận khi chuyển sang Fixed ở cuối mục)

**Tiêu đề:** `[TRIP][ITIN] Điểm đến của chuyến đi và tên địa điểm dài hơn 255 ký tự rơi xuống lỗi CSDL “Data too long”`

**Labels:** `bug` `module:trip` `module:itin` `severity:minor` `priority:P3`

**Đính kèm:** `test-evidence/nfr/BUG9-backend-log-excerpt.txt` (trích các dòng lỗi từ `nfr/zap/reports/backend.log`)

**Nội dung:**

**Mã TC:** TC-NFR-003 (phát hiện qua log backend khi quét OWASP ZAP lần cuối). Test hồi quy sẽ bổ sung: TC-TRIP-036, TC-ITIN-051.
**Mức độ / Ưu tiên:** Minor / P3
**Môi trường:** Local – nhánh main – OWASP ZAP 2.17.1, Postman
**Các bước tái hiện:**

1. Gọi `POST /api/trips` với `destination` dài 256 ký tự (title và ngày hợp lệ).
2. Gọi `POST /api/trips/days/{dayId}/destinations` với `placeName` dài 256 ký tự (không phải điểm tự ghim, có tọa độ hợp lệ).

**Kết quả thực tế:** Cả hai yêu cầu đều qua tầng nghiệp vụ và bị CSDL từ chối (`Data too long for column 'destination'` và `Data too long for column 'place_name'`). Server ghi log ERROR kèm stack trace; client chỉ nhận 400 “Lỗi: Có lỗi xảy ra. Vui lòng thử lại sau.”, không biết sai ở trường nào.
**Kết quả mong đợi:** Trả 400 với thông báo rõ trường bị sai (ví dụ “Điểm đến dài tối đa 255 ký tự”, “Tên địa điểm dài tối đa 255 ký tự”), không gọi tới CSDL.
**Minh chứng:** trích log backend (đính kèm).
**Phân tích sơ bộ:** Cùng nhóm với BUG-5 và BUG-8: chưa kiểm tra độ dài `destination` trong `TripService.createTrip`, và chưa kiểm tra `placeName` (khi không phải điểm tự ghim) trong `TripDestinationService.addDestinationToDay`. Cần rà thêm các API sửa tương ứng.

**Bình luận khi chuyển issue #10 sang Fixed** (dán vào issue, đính kèm `test-evidence/unit/BUG9-before-fix.txt` và `BUG9-after-fix.txt`):

> Đã sửa (11/12/2026), commit `fix(trip,itin): chặn điểm đến và tên địa điểm dài hơn 255 ký tự` (Refs #10).
>
> - `TripService.createTrip`: `destination` dài hơn 255 ký tự trả 400 “Điểm đến dài tối đa 255 ký tự”, không lưu. Khi không nhập tên, tên tự sinh “Chuyến đi đến …” được cắt cho vừa 255 ký tự (trước đây điểm đến 242–255 ký tự cũng làm tràn cột `title`).
> - `TripDestinationService.addDestinationToDay`: tên địa điểm tự nhập dài hơn 255 ký tự trả 400 “Tên địa điểm dài tối đa 255 ký tự”, không lưu. API sửa tên chỉ áp dụng cho điểm tự ghim, vốn đã giới hạn 120 ký tự.
>
> Test hồi quy: TC-TRIP-036 (`TripServiceTest.destination256_isRejected`, Newman), TC-ITIN-051 (`TripDestinationServiceTest.placeName256_isRejected`, Newman). Trước khi sửa: 2 test fail; sau khi sửa: pass.

---

# Đợt 2 – BUG-10 … BUG-17 (11 mô-đun mở rộng, phát hiện 12/12/2026)

Cách dùng giống đợt 1. Nhãn có thể còn thiếu: `module:exp`, `module:rev`, `module:soc`, `module:part`, `module:place`, `module:admin`, `module:recruit`.
Cả 8 lỗi đã có bản sửa trên nhánh `test/extended-modules` (chưa merge), nên sau khi tạo issue chuyển sang **In Progress**; khi PR sửa được merge thì chuyển **Fixed → Closed**.

---

## BUG-10 · Backend

**Tiêu đề:** `[EXP] Bị từ chối quyền ở chi phí trả 400 “Lỗi: …” thay vì 403`

**Labels:** `bug` `module:exp` `severity:minor` `priority:P3`

**Đính kèm:** `test-evidence/unit/BUG10-before-fix.txt`

**Nội dung:**

**Mã TC:** TC-EXP-011, TC-EXP-013, TC-EXP-021, TC-EXP-022
**Mức độ / Ưu tiên:** Minor / P3
**Môi trường:** Local – nhánh main – Postman, JUnit 5 + Mockito
**Các bước tái hiện:**

1. Đăng nhập bằng người không thuộc chuyến đi X. Gọi `GET /api/trips/{X}/expenses` và `GET /api/trips/{X}/expenses/settlement`.
2. Đăng nhập bằng một thành viên của X nhưng không phải người trả khoản chi E. Gọi `PUT /api/trips/{X}/expenses/{E}` (hoặc `DELETE`).

**Kết quả thực tế:** Cả hai đều bị chặn đúng, nhưng trả **HTTP 400** với nội dung “Lỗi: Bạn không có quyền …”. Client không phân biệt được lỗi quyền với lỗi nhập liệu.
**Kết quả mong đợi:** Trả **HTTP 403** kèm thông báo quyền; dữ liệu không đổi. Chuyến đi không tồn tại thì trả 404.
**Minh chứng:** log test trước khi sửa (đính kèm). `ExpenseServiceTest.stranger_isForbidden` và `otherMember_isForbidden` fail.
**Phân tích sơ bộ:** `ExpenseService` ném `Exception` chung, và `ExpenseController` chuyển mọi `Exception` thành 400. Cách sửa: ném `TripAccessException(FORBIDDEN/NOT_FOUND)` và để controller trả về đúng mã trạng thái đó.

---

## BUG-11 · Backend

**Tiêu đề:** `[REV] Người không xem được chuyến đi riêng tư vẫn đọc và viết bình luận của chuyến đó`

**Labels:** `bug` `module:rev` `severity:major` `priority:P2`

**Đính kèm:** `test-evidence/unit/BUG11-BUG12-before-fix.txt`

**Nội dung:**

**Mã TC:** TC-REV-017, TC-REV-018, TC-REV-022, TC-REV-023
**Mức độ / Ưu tiên:** Major / P2
**Môi trường:** Local – nhánh main – Postman, JUnit 5 + Mockito
**Các bước tái hiện:**

1. Chuyến đi X ở chế độ riêng tư. Đăng nhập bằng người không phải thành viên của X.
2. Gọi `GET /api/trips/{X}/comments`.
3. Gọi `POST /api/trips/{X}/comments` với body `{ "content": "xin chào" }`.

**Kết quả thực tế:** Bước 2 trả về toàn bộ bình luận của chuyến riêng tư. Bước 3 lưu được bình luận.
**Kết quả mong đợi:** Cả hai trả **404 “Không tìm thấy chuyến đi”**, giống như chuyến không tồn tại để không lộ chuyến riêng tư, và không có gì được lưu.
**Minh chứng:** log test trước khi sửa (đính kèm). `TripCommentServiceTest.stranger_cannotReadComments` và `stranger_cannotComment` fail.
**Phân tích sơ bộ:** `TripCommentService` chỉ tìm chuyến theo id mà không gọi `TripService.canView`. API GET thậm chí không nhận `Principal`.

---

## BUG-12 · Backend

**Tiêu đề:** `[REV] Bình luận rỗng hoặc quá 1.000 ký tự không bị chặn; trả lời được bình luận của chuyến đi khác`

**Labels:** `bug` `module:rev` `severity:minor` `priority:P3`

**Đính kèm:** `test-evidence/unit/BUG11-BUG12-before-fix.txt`

**Nội dung:**

**Mã TC:** TC-REV-019, TC-REV-020, TC-REV-024
**Mức độ / Ưu tiên:** Minor / P3
**Môi trường:** Local – nhánh main – Postman, JUnit 5 + Mockito
**Các bước tái hiện:**

1. Thành viên của chuyến X gọi `POST /api/trips/{X}/comments` với `content` là `"   "`, sau đó là chuỗi 1.001 ký tự.
2. Gọi `POST /api/trips/{X}/comments` với `parentId` là id một bình luận thuộc chuyến Y.

**Kết quả thực tế:** Bình luận chỉ có khoảng trắng được lưu. Bình luận 1.001 ký tự được lưu. Bình luận trả lời được gắn vào bình luận của chuyến khác.
**Kết quả mong đợi:** Trả 400 “Nội dung bình luận không được để trống.” hoặc “Bình luận tối đa 1000 ký tự.”, và không lưu. Trả lời bình luận của chuyến khác cũng bị từ chối. Nội dung được cắt khoảng trắng hai đầu; đúng 1.000 ký tự vẫn hợp lệ.
**Minh chứng:** log test trước khi sửa (đính kèm). `TripCommentServiceTest.content_isValidated` và `replyToOtherTrip_isRejected` fail.
**Phân tích sơ bộ:** `addComment` lưu thẳng `request.getContent()` và chỉ kiểm tra rằng bình luận gốc tồn tại.

---

## BUG-13 · Backend

**Tiêu đề:** `[SOC] Tên địa điểm của bài viết dài hơn 255 ký tự không được kiểm tra, rơi xuống lỗi CSDL`

**Labels:** `bug` `module:soc` `severity:minor` `priority:P3`

**Đính kèm:** `test-evidence/unit/BUG13-before-fix.txt`

**Nội dung:**

**Mã TC:** TC-SOC-006, TC-SOC-017
**Mức độ / Ưu tiên:** Minor / P3
**Môi trường:** Local – nhánh main – Postman, JUnit 5 + Mockito
**Các bước tái hiện:** Gọi `POST /api/posts` (multipart) với `locationName` dài 256 ký tự.
**Kết quả thực tế:** Tầng nghiệp vụ không chặn, và CSDL từ chối với lỗi “Data too long for column 'location_name'”.
**Kết quả mong đợi:** Trả 400 “Tên địa điểm tối đa 255 ký tự.”; đúng 255 ký tự vẫn được.
**Minh chứng:** log test trước khi sửa (đính kèm). `PostServiceTest.locationNameLength` fail.
**Phân tích sơ bộ:** `PostService.createPost` gán `locationName` mà không kiểm tra độ dài, trong khi cột là VARCHAR(255).

---

## BUG-14 · Backend

**Tiêu đề:** `[PART] Ghi chú, ảnh và lý do giờ đặc biệt của cơ sở đối tác không kiểm tra độ dài, rơi xuống lỗi CSDL`

**Labels:** `bug` `module:part` `severity:minor` `priority:P3`

**Đính kèm:** `test-evidence/unit/BUG14-before-fix.txt`

**Nội dung:**

**Mã TC:** TC-PART-018, TC-PART-020, TC-PART-021, TC-PART-034
**Mức độ / Ưu tiên:** Minor / P3
**Môi trường:** Local – nhánh main – Postman, JUnit 5 + Mockito
**Các bước tái hiện:** Đối tác đã được duyệt có cơ sở B.

1. Gọi `POST /api/partner/businesses/{B}/notes` với `title` dài 256 ký tự.
2. Thêm ảnh có `caption` dài 501 ký tự, hoặc `mediaUrl` dài 1.001 ký tự.
3. Thêm giờ đặc biệt có lý do (`note`) dài 256 ký tự.

**Kết quả thực tế:** Cả ba trường hợp không bị chặn ở tầng nghiệp vụ; CSDL báo “Data too long”.
**Kết quả mong đợi:** Trả 400 kèm thông báo rõ ràng, chẳng hạn “Tiêu đề ghi chú không được vượt quá 255 ký tự.”, và không ghi gì vào CSDL.
**Minh chứng:** log test trước khi sửa (đính kèm). 3 ca của `PartnerBusinessFlowTest` fail.
**Phân tích sơ bộ:** `PartnerMediaNoteService` và `PartnerBusinessScheduleService` không đối chiếu dữ liệu với độ dài cột (255/500/1000/40).

---

## BUG-15 · Backend

**Tiêu đề:** `[PLACE] Gợi ý địa điểm theo chuyến đi không kiểm tra quyền xem chuyến đi`

**Labels:** `bug` `module:place` `severity:minor` `priority:P3`

**Đính kèm:** `test-evidence/unit/BUG15-before-fix.txt`

**Nội dung:**

**Mã TC:** TC-PLACE-017, TC-PLACE-020
**Mức độ / Ưu tiên:** Minor / P3
**Môi trường:** Local – nhánh main – Postman, JUnit 5 + Mockito
**Các bước tái hiện:** Chuyến đi X ở chế độ riêng tư. Đăng nhập bằng người ngoài, rồi gọi `GET /api/v1/trips/{X}/recommendations/places` hoặc `GET /api/v1/places/discover?tripId={X}`.
**Kết quả thực tế:** API trả gợi ý dựa trên điểm đến và sở thích của chuyến riêng tư, nên gián tiếp lộ điểm đến của chuyến.
**Kết quả mong đợi:** Trả 404 “Không tìm thấy chuyến đi”, giống như chuyến không tồn tại.
**Minh chứng:** log test trước khi sửa (đính kèm). `RecommendationAccessTest.privateTrip_isRejected` fail.
**Phân tích sơ bộ:** `RecommendationService` đọc chuyến theo id mà không gọi `TripService.canView`.

---

## BUG-16 · Backend

**Tiêu đề:** `[ADMIN][PART] Bảng điều khiển Admin và bảng điều khiển đối tác trả 500 trên lược đồ sinh từ entity (cột partner_submissions.created_at không tồn tại)`

**Labels:** `bug` `module:admin` `module:part` `severity:minor` `priority:P3`

**Đính kèm:** `test-evidence/unit/BUG16-before-fix.txt`, `test-evidence/unit/BUG16-partner-dashboard-before-fix.txt`, `api-tests/reports/backend.log` (lần chạy Newman đầu)

**Nội dung:**

**Mã TC:** TC-ADMIN-012, TC-ADMIN-015, TC-PART-038, TC-PART-040
**Mức độ / Ưu tiên:** Minor / P3
**Môi trường:** Local – CSDL kiểm thử dựng bằng `ddl-auto=create` (travelplatform_api_test, travelplatform_test) – Newman, JUnit 5 + Spring Boot Test
**Các bước tái hiện:** Trên CSDL mà Hibernate sinh từ entity:

1. Đăng nhập Admin, gọi `GET /api/admin/dashboard`.
2. Đăng nhập đối tác đã được duyệt, gọi `GET /api/partner/dashboard`.

**Kết quả thực tế:** Cả hai trả HTTP 500 với lỗi “Unknown column 'created_at'” / “Unknown column 's.created_at'” trên bảng partner_submissions. Lỗi ở bảng điều khiển đối tác được phát hiện thêm ngày 14/12/2026 khi review kiểm thử.
**Kết quả mong đợi:** Trả HTTP 200: bảng điều khiển Admin có số liệu, hoạt động 14 ngày và hàng chờ; bảng điều khiển đối tác có số cơ sở và các lần gửi duyệt gần nhất.
**Minh chứng:** log test và log backend (đính kèm).
**Phân tích sơ bộ:** Câu SQL native trong `AdminDashboardService` và `PartnerDashboardService` đọc `partner_submissions.created_at`. Cột này chỉ có trong file SQL production, còn entity `PartnerSubmission` không khai báo nó. CSDL production không bị ảnh hưởng, vì vậy mức độ là Minor. Cách sửa: dùng `submitted_at` (NOT NULL, mặc định CURRENT_TIMESTAMP) và khai báo cột này trong entity.

---

## BUG-17 · Backend

**Tiêu đề:** `[RECRUIT] Thông báo bài tuyển kiểm duyệt viên không được tạo: cột id mơ hồ trong ON DUPLICATE KEY UPDATE`

**Labels:** `bug` `module:recruit` `severity:major` `priority:P2`

**Đính kèm:** `test-evidence/unit/BUG17-before-fix.txt`, `api-tests/reports/backend.log` (lần chạy Newman đầu)

**Nội dung:**

**Mã TC:** TC-RECRUIT-022 (lộ ra ở TC-RECRUIT-015)
**Mức độ / Ưu tiên:** Major / P2
**Môi trường:** Local – MySQL 8 – Newman, JUnit 5 + Spring Boot Test
**Các bước tái hiện:** Admin tạo và đăng một bài tuyển kiểm duyệt viên (`POST /api/admin/moderator-recruitments` với `"publish": true`). Sau đó Traveller mở danh sách thông báo.
**Kết quả thực tế:** API đăng bài vẫn trả 200, nhưng log backend có WARN “Column 'id' in field list is ambiguous”, và không Traveller nào nhận được thông báo.
**Kết quả mong đợi:** Mỗi Traveller đang hoạt động nhận đúng 1 thông báo, kể cả khi lệnh gửi bị gọi lại. Kiểm duyệt viên và tài khoản bị khóa không nhận.
**Minh chứng:** log test và log backend (đính kèm).
**Phân tích sơ bộ:** `NotificationRepository.broadcastToActiveTravellers` dùng `INSERT … SELECT … ON DUPLICATE KEY UPDATE id = id`, và MySQL không biết `id` thuộc bảng nào. Lỗi này xảy ra ở mọi CSDL MySQL. Cách sửa: viết rõ `notifications.id = notifications.id`, và khai báo ràng buộc duy nhất `(recipient_id, dedupe_key)` trong entity cho khớp với lược đồ production.
