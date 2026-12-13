# Dữ liệu khởi tạo MySQL

MySQL chạy **mọi file `.sql` trong thư mục này một lần duy nhất**, khi volume `db-data` còn trống (lần `docker compose up` đầu tiên). Các file `.sql` ở đây bị `.gitignore` bỏ qua: chúng chứa dữ liệu thật, không commit.

Chọn **một** trong hai:

- **Mang dữ liệu đang có trên máy lên** (giữ tài khoản, chuyến đi, 50 đối tác demo): trên máy dev chạy

  ```powershell
  mysqldump -u root -p --databases travel_platform_db --routines --triggers --single-transaction --set-gtid-purged=OFF > 01-data.sql
  ```

  rồi chép `01-data.sql` vào thư mục này trên server.
- **Cài mới hoàn toàn**: chép `database/travel_platform_db_merged.sql` vào đây. Backend tự chạy các migration Flyway còn thiếu khi khởi động.

Muốn khởi tạo lại từ đầu (XÓA HẾT dữ liệu trên server): `docker compose down -v` rồi `up` lại.
