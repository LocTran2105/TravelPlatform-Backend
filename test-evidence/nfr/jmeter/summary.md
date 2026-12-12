
### TC-NFR-001 – perf.jtl (tiêu chí: p95 mỗi API < 500 ms)

| API | Mẫu | Lỗi | Lỗi % | TB (ms) | p95 (ms) | p99 (ms) | Max (ms) | Throughput (req/s) |
|---|---:|---:|---:|---:|---:|---:|---:|---:|
| GET my-trips | 300 | 0 | 0.00 | 27 | 37 | 42 | 47 | 42.1 |
| GET chi tiết chuyến đi | 300 | 0 | 0.00 | 30 | 40 | 51 | 55 | 42.2 |
| GET tìm địa điểm | 300 | 0 | 0.00 | 51 | 69 | 90 | 187 | 42.1 |
| TỔNG | 900 | 0 | 0.00 | 36 | 62 | 72 | 187 | 125.3 |

Kết luận TC-NFR-001: ĐẠT

### TC-NFR-002 – load.jtl (tiêu chí: tỉ lệ lỗi < 1%)

| API | Mẫu | Lỗi | Lỗi % | TB (ms) | p95 (ms) | p99 (ms) | Max (ms) | Throughput (req/s) |
|---|---:|---:|---:|---:|---:|---:|---:|---:|
| Tải – GET my-trips | 15305 | 0 | 0.00 | 19 | 33 | 46 | 117 | 51.1 |
| Tải – GET chi tiết chuyến đi | 15293 | 0 | 0.00 | 22 | 36 | 49 | 107 | 51.1 |
| Tải – GET tìm địa điểm | 15280 | 0 | 0.00 | 46 | 83 | 106 | 179 | 51.0 |
| Tải – GET bảng tin cộng đồng | 15268 | 0 | 0.00 | 15 | 27 | 40 | 102 | 51.0 |
| TỔNG | 61146 | 0 | 0.00 | 26 | 59 | 87 | 179 | 203.9 |

Kết luận TC-NFR-002: ĐẠT
