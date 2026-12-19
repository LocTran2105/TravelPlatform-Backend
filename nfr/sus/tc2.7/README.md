# TC2.7 – Thực nghiệm với người dùng và cải tiến theo phản hồi

| Tệp | Dùng khi |
|---|---|
| `01-ke-hoach.md` | Chốt và commit trước buổi đầu tiên |
| `02-kich-ban-dieu-phoi.md` | Chuẩn bị dữ liệu mẫu và chạy từng buổi |
| `03-mau-bien-ban.md` | Chép ra một bản cho mỗi người |
| `04-tin-nhan-moi.md` | Mời, nhắc lịch, cảm ơn |
| `google-forms.gs` | Tạo Form A (đồng ý, thông tin chung) và Form B (SUS, câu hỏi mở) |
| `data/*.csv` | Nhập số liệu hai vòng |
| `compare_rounds.py` | Kiểm tra dữ liệu và in bảng so sánh |

## Nhập số liệu

- `participants.csv`: danh sách ẩn danh, mỗi người một dòng. `cung_lop` ghi `C` nếu là bạn cùng lớp của nhóm, `K` nếu không.
- `tasks.csv`: mỗi người 8 dòng (T1–T8). `hoan_thanh` là 1 hoặc 0; tác vụ bị dừng vẫn ghi thời gian đã dùng.
- `sus.csv`: chép câu trả lời Form B vào Q1–Q10, giữ nguyên số 1–5, không đảo điểm câu chẵn.
- `issues.csv`: `diem_uu_tien` = `so_nguoi_gap` × `muc_nghiem_trong`.

Không nhập buổi chạy thử P00. Không đưa tên, liên hệ, phiếu đồng ý, biên bản đã điền hay bản ghi màn hình vào repo; thư mục `bien-ban/` đã nằm trong `.gitignore`.

## Tính kết quả

```
python nfr/sus/tc2.7/compare_rounds.py
```

Chạy được ngay sau vòng 1; có đủ hai vòng thì thêm cột chênh lệch.
