// Dữ liệu mẫu cho kiểm thử hiệu năng (TC-NFR-001/002), CHỈ chạy trên CSDL kiểm thử (*_test):
//   - 5.000 địa điểm OSM ở 5 điểm đến (để API tìm địa điểm chạy trên bảng có dữ liệu thật sự)
//   - user_a có 20 chuyến đi, mỗi chuyến 3 ngày × 4 điểm đến
// Chạy sau api-tests/seed.js:  API_TEST_DB=travelplatform_perf_test node nfr/seed-perf.js
const path = require('path');
const mysql = require(path.join(__dirname, '..', 'api-tests', 'node_modules', 'mysql2', 'promise'));

const DB = process.env.API_TEST_DB || 'travelplatform_perf_test';
if (!/_test$/.test(DB)) {
  console.error(`[seed-perf] Từ chối chạy trên CSDL "${DB}": tên CSDL kiểm thử phải kết thúc bằng _test`);
  process.exit(1);
}
const DESTS = [['Đà Lạt', 11.94, 108.45], ['Hội An', 15.88, 108.33], ['Huế', 16.46, 107.59], ['Nha Trang', 12.24, 109.19], ['Hà Nội', 21.03, 105.85]];
const KINDS = [['Quán cà phê', 'RESTAURANT'], ['Nhà hàng', 'RESTAURANT'], ['Khách sạn', 'ACCOMMODATION'], ['Bảo tàng', 'ATTRACTION'], ['Chợ', 'ATTRACTION']];

async function main() {
  const conn = await mysql.createConnection({
    host: process.env.DB_HOST || 'localhost', port: Number(process.env.DB_PORT || 3306),
    user: process.env.DB_USERNAME, password: process.env.DB_PASSWORD, database: DB,
  });
  const rows = [];
  for (let i = 0; i < 5000; i++) {
    const [dest, lat, lng] = DESTS[i % DESTS.length];
    const [kind, type] = KINDS[Math.floor(i / DESTS.length) % KINDS.length];
    rows.push(['OSM', `perf-${i}`, `${kind} ${dest} số ${i}`, `${i} Đường Kiểm Thử, ${dest}`, dest, type,
      (lat + (i % 97) / 1000).toFixed(7), (lng + (i % 89) / 1000).toFixed(7), 'VND']);
  }
  for (let i = 0; i < rows.length; i += 1000) {
    await conn.query(
      'INSERT INTO places (provider, provider_place_id, name, address, destination, place_type, latitude, longitude, currency, created_at, updated_at) VALUES '
      + rows.slice(i, i + 1000).map(() => '(?,?,?,?,?,?,?,?,?,NOW(),NOW())').join(','),
      rows.slice(i, i + 1000).flat());
  }
  console.log(`[seed-perf] ${rows.length} địa điểm`);
  await conn.end();
}
main().catch((e) => { console.error('[seed-perf] lỗi:', e.message); process.exit(1); });
