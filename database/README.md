# Cơ sở dữ liệu – cài đặt và cập nhật

Từ 29/11/2026 backend dùng **Flyway**: mỗi lần khởi động, backend tự chạy các file migration mới trong
`src/main/resources/db/migration`. Pull code về rồi chạy backend là DB tự cập nhật, không cần hỏi nhau
"đã chạy SQL chưa".

File [`travel_platform_db_merged.sql`](travel_platform_db_merged.sql) vẫn là **bản cài đặt đầy đủ**: máy
mới clone về chạy file này là có ngay DB chuẩn.

## 1. Máy mới clone về

1. Chạy toàn bộ `database/travel_platform_db_merged.sql` (MySQL Workbench hoặc `mysql -u root -p < ...`).
   File này **xóa và tạo lại** database `travel_platform_db`.
2. Tạo file `.env` từ `.env.example`, điền giá trị (nhớ `JWT_SECRET`).
3. Khởi động backend. Flyway thấy DB chưa có bảng `flyway_schema_history` nên đánh dấu
   "phiên bản 1", rồi chạy V2, V3... Các file này viết theo kiểu chạy lại không lỗi nên không đụng
   tới những gì file gộp đã tạo.

> Không khởi động backend trên một database **rỗng** (chưa chạy file gộp): migration chỉ chứa phần
> thay đổi, không chứa toàn bộ bảng.

## 2. Máy đang dùng (đã có DB)

Chỉ cần pull code và khởi động backend. Lần đầu bật Flyway, DB được đánh dấu phiên bản 1 và V2 bù những
bảng/cột còn thiếu (trip_stays, tuyển kiểm duyệt viên, bản chụp lịch trình...). Xem trạng thái:

```sql
SELECT installed_rank, version, description, success, installed_on
FROM flyway_schema_history ORDER BY installed_rank;
```

## 3. Thêm thay đổi cấu trúc DB mới

1. Tạo file mới, **số phiên bản tăng dần, không sửa file cũ đã đẩy lên git**:
   `src/main/resources/db/migration/V3__mo_ta_ngan.sql` (hai dấu gạch dưới sau số).
2. Viết theo kiểu **chạy lại không lỗi**, dùng các thủ tục có sẵn (tạo trong V2):

   ```sql
   CREATE TABLE IF NOT EXISTS ten_bang (...);
   CALL tp_add_column('posts', 'pinned', 'BOOLEAN NOT NULL DEFAULT FALSE AFTER status');
   CALL tp_add_index('posts', 'idx_posts_pinned', 'KEY idx_posts_pinned (pinned)');
   CALL tp_add_fk('posts', 'fk_posts_x', 'CONSTRAINT fk_posts_x FOREIGN KEY (x_id) REFERENCES x(id)');
   CALL tp_modify_column('posts', 'title', 'VARCHAR(300) NOT NULL');
   -- Dữ liệu mẫu: INSERT ... WHERE NOT EXISTS (...)  hoặc  INSERT IGNORE
   ```

   Không dùng `ALTER TABLE ... ADD COLUMN` trần: chạy trên DB cài mới từ file gộp sẽ báo trùng cột.
3. **Dán nguyên nội dung file đó vào cuối `travel_platform_db_merged.sql`** (file gộp đã có sẵn các
   thủ tục `tp_*`), để máy cài mới vẫn đủ bảng.
4. Commit cả hai file cùng lúc.

Nếu một migration bị lỗi giữa chừng, backend không khởi động được và Flyway ghi dòng `success = 0`.
Sửa file lỗi, xóa dòng đó (`DELETE FROM flyway_schema_history WHERE success = 0;`) rồi chạy lại.

Tắt Flyway tạm thời (ví dụ khi đang thử DB khác): đặt `FLYWAY_ENABLED=false` trong `.env`.

## 4. Seed dữ liệu đối tác

Xem `database/seed-partners/` (công cụ seed và dữ liệu từng đợt).
