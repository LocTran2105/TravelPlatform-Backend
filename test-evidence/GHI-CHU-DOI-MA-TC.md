# Ghi chú đổi mã test case AUTH (11/12/2026)

Ngày 11/12/2026, yêu cầu kiểm tra định dạng email khi đăng ký được bỏ khỏi phạm vi. Vì vậy:

- TC-AUTH-005 (Đăng ký với email sai định dạng) bị xóa khỏi RTM, Postman và unit test.
- AC-AUTH-02 không còn điều kiện “email phải đúng định dạng”.
- Các mã TC-AUTH-006 → TC-AUTH-054 được đánh lại thành TC-AUTH-005 → TC-AUTH-053 (mỗi mã giảm 1). TC-AUTH-001 → 004 giữ nguyên.
- Lớp E2E đổi tên theo mã mới: `TCAUTH018Test` → `TCAUTH017Test`, `TCAUTH031Test` → `TCAUTH030Test`.

Các thư mục `final/` và báo cáo coverage đã chạy lại với mã mới.

Log của những lần chạy trước ngày đổi mã vẫn giữ nguyên làm bản ghi lịch sử, nên còn dùng mã cũ:

- `api/run1/`
- `e2e/run1/`, `e2e/run2/`, `e2e/run3/`
- `unit/*-before-fix.txt`

Khi đọc các log này, mã TC-AUTH-0xx từ 006 trở lên ứng với mã mới nhỏ hơn 1. Ví dụ, TC-AUTH-018 cũ là TC-AUTH-017 mới.
