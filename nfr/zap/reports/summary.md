### TC-NFR-003 – OWASP ZAP (tiêu chí: 0 cảnh báo High)

| Mức | Số loại cảnh báo |
|---|---:|
| High | 0 |
| Medium | 0 |
| Low | 1 |
| Informational | 1 |
| False Positive | 1 |

| Mức | Cảnh báo | Số vị trí |
|---|---|---:|
| Low | Cross Site Scripting Weakness (Persistent in JSON Response) | 3 |
| Informational | User Agent Fuzzer | 3 |
| False Positive | Path Traversal | 0 |

Kết luận TC-NFR-003: ĐẠT

Ghi chú: Path Traversal (rule 6) chỉ xuất hiện ở tham số `itemType` (POST /api/trips/days/{id}/destinations) và `username` (PUT /api/users/profile). Lần quét 1 (test-evidence/nfr/zap-run1) đã đối chiếu thủ công: phản hồi khác nhau do thông báo kiểm tra dữ liệu, không đọc được tệp nào trên máy chủ → False Positive, được lọc bằng job alertFilter trong zap-plan. Cũng ở lần quét đó phát hiện BUG-8 (itemType dài gây lỗi 500 lộ “Data too long”), đã sửa và có test hồi quy TC-ITIN-049.
Low – XSS Weakness (Persistent in JSON Response): API trả JSON với Content-Type application/json, giao diện React hiển thị dạng chữ; đã kiểm chứng bằng TC-NFR-005 (E2E, Pass).
