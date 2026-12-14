// Tạo dữ liệu chuyến đi cho kiểm thử hiệu năng qua API (backend kiểm thử): user_a có 20 chuyến đi,
// mỗi chuyến 3 ngày × 4 điểm đến. Dùng: node nfr/prepare-trips.js http://localhost:8081
const BASE = process.argv[2] || 'http://localhost:8081';
const PASSWORD = 'Passw0rd!';

async function call(method, path, token, body) {
  const res = await fetch(BASE + path, {
    method,
    headers: { 'Content-Type': 'application/json', ...(token ? { Authorization: 'Bearer ' + token } : {}) },
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  const text = await res.text();
  if (!res.ok) throw new Error(`${method} ${path} → ${res.status}: ${text.slice(0, 200)}`);
  try { return JSON.parse(text); } catch { return text; }
}

async function main() {
  const { token } = await call('POST', '/api/auth/login', null, { email: 'user.a@example.com', password: PASSWORD });
  for (let i = 1; i <= 20; i++) {
    const trip = await call('POST', '/api/trips', token, {
      title: `Chuyến đi hiệu năng ${i}`, destination: 'Đà Lạt', startDate: '2027-11-01', endDate: '2027-11-03',
    });
    const detail = await call('GET', `/api/trips/${trip.id}`, token);
    for (const day of detail.tripDays) {
      for (let k = 1; k <= 4; k++) {
        await call('POST', `/api/trips/days/${day.id}/destinations`, token, {
          placeName: `Điểm ${k} ngày ${day.dayNumber}`, latitude: 11.94 + k / 100, longitude: 108.45 + k / 100,
          itemType: 'ATTRACTION',
        });
      }
    }
  }
  console.log('[prepare-trips] 20 chuyến đi × 3 ngày × 4 điểm đến cho user_a');
}
main().catch((e) => { console.error('[prepare-trips] lỗi:', e.message); process.exit(1); });
