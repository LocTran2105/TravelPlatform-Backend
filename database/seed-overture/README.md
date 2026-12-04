# Dữ liệu địa điểm cho 10 điểm đến (Overture Maps + điểm tham quan chọn tay)

OpenStreetMap ở Việt Nam còn thiếu nhiều khách sạn, quán ăn, quán cà phê. Thư mục này nạp sẵn dữ liệu
**Overture Maps Places** vào bảng `places` để trợ lý AI, ô tìm kiếm và phần gợi ý có địa điểm thật,
có tọa độ, kéo thả vào lịch trình được.

| Điểm đến | Lưu trú | Ăn uống | Cà phê | Tham quan (chọn tay) |
|---|---|---|---|---|
| Sa Pa | 656 | 317 | 116 | 18 |
| Hà Nội | 2760 | 5643 | 3796 | 19 |
| Hạ Long | 888 | 983 | 498 | 11 |
| Huế | 640 | 1372 | 1174 | 17 |
| Hội An | 1016 | 911 | 525 | 15 |
| Đà Nẵng | 2081 | 1896 | 1758 | 16 |
| Nha Trang | 1220 | 2160 | 1376 | 13 |
| Đà Lạt | 3271 | 1777 | 1452 | 13 (+10 điểm đối tác đã có) |
| Phú Quốc | 1015 | 788 | 288 | 15 |
| TP. Hồ Chí Minh | 3038 | 6466 | 4741 | 20 |

## Import (một lần, chạy lại cũng không sao)

Yêu cầu: MySQL 8.0.19 trở lên và database đã có bảng `places` (file `travel_platform_db_merged.sql`). Không cần migration mới.

- MySQL Workbench: *File → Run SQL Script…* → chọn `out/places-all.sql` → chọn schema `travel_platform_db` → Run.
- Hoặc dòng lệnh: `mysql -u root -p travel_platform_db < out/places-all.sql`

Mỗi file dùng `INSERT … ON DUPLICATE KEY UPDATE` theo khóa `(provider, provider_place_id)`, nên chạy lại
chỉ cập nhật. Dòng đã được Admin gắn với một đối tác (`partner_business_id`) **không bị ghi đè**.
Muốn nạp riêng một nơi thì chạy `out/places-<diem-den>.sql`.

Kiểm tra sau khi import:

```sql
SELECT destination, place_type, COUNT(*) FROM places
WHERE provider = 'OVERTURE' OR JSON_CONTAINS(categories, '"curated=true"')
GROUP BY destination, place_type ORDER BY destination, place_type;
```

Gỡ dữ liệu Overture (nếu cần). Chỉ xóa dòng chưa ai dùng: khóa ngoại của `trip_destinations`, `trip_stays`,
`place_reviews` là `ON DELETE SET NULL`, nên xóa dòng đang dùng sẽ làm điểm trong lịch trình mất liên kết địa điểm.

```sql
DELETE p FROM places p
WHERE p.provider = 'OVERTURE' AND p.partner_business_id IS NULL
  AND NOT EXISTS (SELECT 1 FROM trip_destinations d WHERE d.place_id = p.id)
  AND NOT EXISTS (SELECT 1 FROM trip_stays s WHERE s.place_id = p.id)
  AND NOT EXISTS (SELECT 1 FROM place_reviews r WHERE r.place_id = p.id);
```

## Cách dữ liệu được chọn

- **Lưu trú / ăn uống / cà phê**: lấy tự động trong khung tọa độ trung tâm du lịch của mỗi nơi.
  - Độ tin cậy Overture ≥ 0,6; riêng quán ăn, cà phê ở Hà Nội, TP.HCM, Đà Nẵng ≥ 0,8 (quá nhiều).
  - Bỏ tên rác do dữ liệu nguồn xếp nhầm loại (bất động sản, nội thất, điện máy, spa…).
  - Gộp trùng: cùng tên trong vòng 150 m, hoặc cùng tên và cùng địa chỉ trong vòng 500 m, chỉ giữ một bản. Bỏ bản trùng với địa điểm đối tác đã seed
    trong `../seed-partners`.
- **Điểm tham quan**: chỉ lấy danh sách chọn tay trong `curated-attractions.json`. Mỗi điểm được tìm trên
  OpenStreetMap (qua Photon) trước vì danh thắng lớn được vẽ chuẩn, không thấy mới lấy Overture.
  Kết quả ghép và link Google Maps để soát tay nằm trong `out/curated-report.md`.

Trong DB: `provider = 'OVERTURE'` (hoặc `'OSM'` với điểm tham quan lấy từ OSM), `destination` = tên điểm đến,
`categories` có `source=…`, `overture=<loại gốc>`, `confidence=…`; điểm chọn tay có thêm `curated=true`
(được ưu tiên khi gợi ý điểm tham quan).

## Dựng lại (khi Overture ra bản mới hoặc sửa danh sách)

```bash
pip install duckdb
python build_seed.py              # cả 10 nơi, sinh out/places-*.sql, out/places-all.sql, out/curated-report.md
python build_seed.py sapa hue     # chỉ vài nơi
python build_seed.py --refresh    # tải lại dữ liệu Overture thay vì dùng cache
```

Đổi bản phát hành ở hằng `RELEASE` trong `build_seed.py` (danh sách bản: `s3://overturemaps-us-west-2/release/`).
Dữ liệu tải về được cache trong `.cache/` (không commit). Lần đầu mất khoảng 2–3 phút.

## Giấy phép và ghi nguồn

- Overture Maps Places: CDLA-Permissive-2.0 (một phần Apache-2.0, CC0-1.0), © Overture Maps Foundation.
  Được lưu vào DB và hiển thị; phải ghi nguồn. Ứng dụng ghi "© Overture Maps Foundation" ở thẻ gợi ý của AI
  và ô xem nhanh địa điểm.
- Điểm tham quan lấy từ OpenStreetMap: ODbL, © OpenStreetMap contributors (ứng dụng đã ghi nguồn sẵn).
