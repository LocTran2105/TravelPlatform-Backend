# Kế hoạch thực nghiệm với người dùng thực tế (TC2.7)

Tài liệu này chốt **trước buổi đầu tiên** của vòng 1. Sau đó chỉ sửa khi có lý do, và ghi lại ở mục 8.

## 1. Mục tiêu

1. Đo mức độ người dùng mới tự hoàn thành được các việc chính trên TravelPlatform (https://tripmates.id.vn).
2. Tìm các vấn đề sử dụng nặng nhất, cải tiến rồi đo lại để kiểm chứng.

## 2. Người tham gia

| | Vòng 1 | Vòng 2 |
|---|---|---|
| Số người | 6 (P01–P06) | 10 người mới (P07–P16) |
| Mục đích | Tìm vấn đề, lấy số liệu gốc | Kiểm chứng sau cải tiến |

**Điều kiện tham gia** (đủ cả ba):

- 18–35 tuổi.
- Đã đi du lịch tự túc ít nhất 1 lần trong 12 tháng qua.
- Chưa từng dùng TravelPlatform và không tham gia làm đề tài.

Mỗi vòng có ít nhất một nửa số người không phải bạn cùng lớp của nhóm. Một người chỉ tham gia một vòng.

## 3. Cách tiến hành

- Làm từng người một, có người điều phối, gặp trực tiếp hoặc qua Google Meet có chia sẻ màn hình, khoảng 35–40 phút.
- Dùng máy tính, trình duyệt Chrome, giao diện tiếng Việt.
- Người tham gia tự làm 8 tác vụ và nói ra suy nghĩ; người điều phối chỉ quan sát (xem `02-kich-ban-dieu-phoi.md`).
- Trả lời bảng hỏi SUS ngay sau tác vụ cuối, trước khi trao đổi thêm.
- Có 1 buổi chạy thử (P00) để chỉnh kịch bản. Số liệu P00 không tính vào kết quả.

## 4. Tác vụ

| # | Tác vụ | Hoàn thành khi | Giới hạn |
|---|---|---|---|
| T1 | Đăng ký bằng email, xác minh, đăng nhập | Đăng nhập được bằng tài khoản vừa tạo | 6 phút |
| T2 | Tạo chuyến đi Đà Lạt 3 ngày, thêm 2 địa điểm vào Ngày 1 | Chuyến đi có 3 ngày, Ngày 1 có ít nhất 2 địa điểm | 5 phút |
| T3 | Mời bạn đồng hành với quyền chỉnh sửa | Gửi được lời mời tới đúng email, quyền "Có thể chỉnh sửa" | 3 phút |
| T4 | Lấy liên kết chỉ xem | Sao chép được liên kết ở quyền "Chỉ xem" | 3 phút |
| T5 | Báo cáo bài viết không phù hợp | Gửi được báo cáo cho đúng bài mẫu | 3 phút |
| T6 | Sao chép lịch trình của người khác | Có chuyến đi mới chép từ bài mẫu | 3 phút |
| T7 | Tối ưu lộ trình Ngày 1 của chuyến vừa sao chép | Áp dụng được thứ tự mới | 3 phút |
| T8 | Ghi khoản chi 300.000đ cho bữa tối | Khoản chi hiện trong mục Chi phí của chuyến đi | 3 phút |

T1–T5 trùng với TC-NFR-009 (`../README.md`).

**Không hoàn thành** nếu xảy ra một trong các trường hợp: cần người điều phối trợ giúp, quá giới hạn thời gian, bỏ cuộc, hoặc tưởng đã xong nhưng chưa đạt điều kiện trên.

## 5. Chỉ số và ngưỡng đạt

| Chỉ số | Cách tính | Ngưỡng ở vòng 2 |
|---|---|---|
| Tỉ lệ hoàn thành tác vụ | số lượt hoàn thành ÷ tổng số lượt | ≥ 90% (tối đa 8 lượt hỏng trên 80) |
| Điểm SUS trung bình | câu lẻ: điểm − 1; câu chẵn: 5 − điểm; tổng × 2,5 | ≥ 80 |
| Thời gian hoàn thành | trung vị, chỉ tính lượt hoàn thành | giảm so với vòng 1 |
| Số lỗi | trung bình trên một lượt làm | giảm so với vòng 1 |
| Số lần trợ giúp | trung bình trên một lượt làm | giảm so với vòng 1 |

**Một lỗi** là một thao tác sai hướng người dùng phải quay lại: vào nhầm trang, chọn nhầm nút, nhập sai bị báo lỗi.

**Thời gian** tính từ lúc người tham gia đọc xong thẻ tác vụ đến lúc đạt điều kiện hoàn thành. Ở T1, thời gian chờ email xác minh vẫn được tính.

## 6. Chọn vấn đề để cải tiến

Điểm ưu tiên = số người gặp × mức nghiêm trọng. Chọn 3–5 vấn đề điểm cao nhất sau vòng 1.

| Mức | Ý nghĩa |
|---|---|
| 1 | Khó chịu nhẹ, không ảnh hưởng kết quả |
| 2 | Làm chậm, người dùng tự vượt qua được |
| 3 | Gây nhầm lẫn lớn, nhiều người cần trợ giúp |
| 4 | Không thể hoàn thành tác vụ |

Mỗi vấn đề được chọn có một GitHub issue, một PR và ảnh trước/sau. Mã nguồn của hai bản được gắn tag `ux-round1` và `ux-round2`. Trong một vòng không cập nhật web.

## 7. Lịch

| Ngày | Việc |
|---|---|
| T4 16/12/2026 | Chốt kế hoạch, chuẩn bị dữ liệu mẫu, chạy thử P00 |
| T5 17/12 – T6 18/12 | Vòng 1: 3 người mỗi ngày; tối T6 chọn vấn đề cần sửa |
| T7 19/12 | Cải tiến, kiểm tra, triển khai bản mới |
| CN 20/12 – T2 21/12 | Vòng 2: 5 người mỗi ngày |
| T3 22/12 | Tổng hợp và viết báo cáo |

## 8. Dữ liệu cá nhân, hạn chế và thay đổi

**Dữ liệu cá nhân.** Dữ liệu nộp và đưa lên repo chỉ dùng mã P01–P16. Bảng đối chiếu mã với tên, liên hệ và bản ghi màn hình lưu riêng ngoài repo, xóa sau khi bảo vệ đề tài. Người tham gia có thể dừng hoặc yêu cầu xóa dữ liệu bất cứ lúc nào.

**Hạn chế biết trước.**

- Mẫu nhỏ và hai vòng là hai nhóm người khác nhau, nên chênh lệch chỉ cho thấy xu hướng, chưa phải kết luận thống kê.
- Các tác vụ làm theo thứ tự cố định, nên tác vụ sau có thể dễ hơn do đã quen giao diện.
- Chỉ đo trên máy tính, chưa đại diện cho người dùng điện thoại.

**Buổi bị loại.** Nếu máy chủ hoặc mạng hỏng làm gián đoạn buổi đo, ghi lý do vào biên bản và mời người khác thay. Không loại ai vì kết quả thấp.

**Thay đổi so với kế hoạch.**

| Ngày | Thay đổi | Lý do |
|---|---|---|
| 19/12/2026 (sau vòng 1) | Điều kiện "ít nhất một nửa không phải sinh viên cùng trường" đổi thành "ít nhất một nửa không phải bạn cùng lớp"; cột `cung_truong` đổi thành `cung_lop` | Bám đúng tiêu chí TC2.7 ("không chỉ bạn cùng lớp"). Điều kiện cũ chặt hơn tiêu chí. Không đổi tác vụ, chỉ số hay cách tính |
| 19/12/2026 | Ghi nhận phiên bản vòng 1: web được deploy lại lúc 14:19 ngày 17/12, tức giữa vòng 1. P01, P02 (16/12) dùng bản trước đó. Thay đổi chỉ gồm chuyển hướng tên miền và nâng thư viện, không đổi giao diện | Minh bạch phiên bản. Bản dùng cho vòng 1 gắn nhãn `ux-round1` (Frontend `1cb083a`, Backend `64aa7f1`) |
| 19/12/2026 | Phiên bản vòng 2 gắn nhãn `ux-round2` (Frontend `cfc3f26`, Backend `dc95f3b`), deploy lúc 16:14 ngày 19/12. So với `ux-round1`, chức năng chỉ khác bản sửa V1, V2 (Frontend PR #4) | Để mức thay đổi giữa hai vòng quy được cho phần cải tiến |
