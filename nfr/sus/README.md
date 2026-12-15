# TC-NFR-009 – Khảo sát mức độ dễ dùng (SUS)

**Tiêu chí đạt:** điểm SUS trung bình của 5 người tham gia ≥ 68.
**Người tham gia:** 5 người chưa từng dùng TravelPlatform. Ghi mã người tham gia (P1…P5), không ghi họ tên.

## 1. Năm tác vụ chính (người tham gia tự làm, người điều phối chỉ quan sát)

| # | Tác vụ | Use case |
|---|---|---|
| T1 | Đăng ký tài khoản, xác minh email, đăng nhập | UC_01, UC_03 |
| T2 | Tạo chuyến đi Đà Lạt 3 ngày, thêm 2 địa điểm vào Ngày 1 | UC_12, UC_19, UC_20 |
| T3 | Mời một bạn đồng hành bằng email với quyền “Có thể chỉnh sửa” | UC_32 |
| T4 | Tạo liên kết “Chỉ xem” và gửi cho người khác | UC_34 |
| T5 | Báo cáo một bài viết vi phạm trên Cộng đồng | UC_48 |

Ghi lại cho mỗi tác vụ: hoàn thành (Có/Không), thời gian, số lần cần trợ giúp.

## 2. Bảng hỏi SUS (1 = Hoàn toàn không đồng ý … 5 = Hoàn toàn đồng ý)

1. Tôi nghĩ tôi sẽ muốn dùng hệ thống này thường xuyên.
2. Tôi thấy hệ thống phức tạp một cách không cần thiết.
3. Tôi thấy hệ thống dễ sử dụng.
4. Tôi nghĩ tôi cần người hỗ trợ kỹ thuật mới dùng được hệ thống này.
5. Tôi thấy các chức năng của hệ thống được kết hợp tốt với nhau.
6. Tôi thấy hệ thống có quá nhiều điểm không nhất quán.
7. Tôi nghĩ phần lớn mọi người sẽ học cách dùng hệ thống này rất nhanh.
8. Tôi thấy hệ thống rất rườm rà khi sử dụng.
9. Tôi cảm thấy rất tự tin khi dùng hệ thống.
10. Tôi cần học nhiều thứ trước khi có thể dùng hệ thống này.

## 3. Tính điểm

Điền câu trả lời vào `responses.csv` (mỗi dòng một người, cột Q1…Q10), rồi chạy:

```
python nfr/sus/sus_score.py nfr/sus/responses.csv
```

Công thức: câu lẻ = điểm − 1, câu chẵn = 5 − điểm; tổng × 2,5 → thang 0–100.

## 4. Thực nghiệm hai vòng (TC2.7)

Kế hoạch, kịch bản, biểu mẫu và script so sánh trước/sau cải tiến nằm ở [`tc2.7/`](tc2.7/README.md).
