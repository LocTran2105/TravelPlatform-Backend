// Sinh bộ Postman collection kiểm thử API cho 5 mô-đun cốt lõi (AUTH, TRIP, ITIN, MEM, MOD) + NFR bảo mật.
// Mỗi request kiểm thử có tên bắt đầu bằng mã test case (TC-<MODULE>-<nnn>) để truy vết về sheet Test Cases.
// Request có tên "[Chuẩn bị] ..." chỉ dựng dữ liệu, không phải test case.
// Chạy: node build-collection.js  ->  TravelPlatform.postman_collection.json, local.postman_environment.json
const fs = require('fs');
const path = require('path');

const root = { info: {
  name: 'TravelPlatform – Kiểm thử API mô-đun cốt lõi',
  description: 'Sinh tự động bởi api-tests/build-collection.js. Chạy bằng api-tests/run-api-tests.sh (backend + CSDL kiểm thử riêng).',
  schema: 'https://schema.getpostman.com/json/collection/v2.1.0/collection.json',
}, item: [] };

let moduleFolder = null;
let folder = null;
const tcIds = new Set();

function mod(name) { moduleFolder = { name, item: [] }; root.item.push(moduleFolder); folder = null; }
function sub(name) { folder = { name, item: [] }; moduleFolder.item.push(folder); }

const PRELUDE = (id) => `
const ID = ${JSON.stringify(id)};
const E = (k) => pm.environment.get(k);
const S = (k, v) => pm.environment.set(k, v);
const raw = pm.response.text();
let json = null; try { json = pm.response.json(); } catch (e) { json = null; }
const status = (c) => pm.test(ID + ': HTTP ' + c, () => pm.response.to.have.status(c));
const contains = (t) => pm.test(ID + ': phản hồi chứa "' + t + '"', () => pm.expect(raw).to.include(t));
const notContains = (t) => pm.test(ID + ': phản hồi không chứa "' + t + '"', () => pm.expect(raw).to.not.include(t));
const check = (name, fn) => pm.test(ID + ': ' + name, fn);
const api = (method, p, tok, body, cb) => pm.sendRequest({
  url: E('baseUrl') + p, method,
  header: Object.assign({ 'Content-Type': 'application/json', 'Accept-Language': 'vi' }, tok ? { Authorization: 'Bearer ' + E(tok) } : {}),
  body: body === undefined ? undefined : { mode: 'raw', raw: typeof body === 'string' ? body : JSON.stringify(body) },
}, (err, res) => { if (err) { pm.test(ID + ': lỗi gọi phụ ' + p, () => { throw err; }); return; } cb(res); });
const mail = (to, cb) => pm.sendRequest(E('mailUrl') + '/messages?to=' + encodeURIComponent(to), (err, res) => cb(err ? [] : res.json()));
`;

const PRE_PRELUDE = `
const E = (k) => pm.environment.get(k);
const S = (k, v) => pm.environment.set(k, v);
const api = (method, p, tok, body, cb) => pm.sendRequest({
  url: E('baseUrl') + p, method,
  header: Object.assign({ 'Content-Type': 'application/json', 'Accept-Language': 'vi' }, tok ? { Authorization: 'Bearer ' + E(tok) } : {}),
  body: body === undefined ? undefined : { mode: 'raw', raw: typeof body === 'string' ? body : JSON.stringify(body) },
}, (err, res) => cb(res));
`;

/**
 * name: "TC-XXX-nnn: ..." hoặc "[Chuẩn bị] ..."
 * opt.auth: tên biến token (tokA, tokB...) hoặc null; opt.body: object/chuỗi JSON (chuỗi để chèn {{biến}} số);
 * opt.form: multipart; opt.test: mã kiểm tra; opt.pre: mã chạy trước request; opt.headers: header thêm.
 */
function r(name, method, url, opt = {}) {
  const m = name.match(/^(TC-[A-Z]+-\d{3})/);
  const id = m ? m[1] : '[Chuẩn bị]';
  if (m) tcIds.add(m[1]);
  const header = [{ key: 'Accept-Language', value: 'vi' }];
  if (opt.auth) header.push({ key: 'Authorization', value: `Bearer {{${opt.auth}}}` });
  for (const [k, v] of Object.entries(opt.headers || {})) header.push({ key: k, value: v });
  let body;
  if (opt.form) {
    body = { mode: 'formdata', formdata: opt.form };
  } else if (opt.body !== undefined) {
    header.push({ key: 'Content-Type', value: 'application/json' });
    body = { mode: 'raw', raw: typeof opt.body === 'string' ? opt.body : JSON.stringify(opt.body, null, 2) };
  }
  const event = [];
  if (opt.pre) event.push({ listen: 'prerequest', script: { type: 'text/javascript', exec: (PRE_PRELUDE + opt.pre).split('\n') } });
  event.push({ listen: 'test', script: { type: 'text/javascript', exec: (PRELUDE(id) + (opt.test || '')).split('\n') } });
  (folder || moduleFolder).item.push({
    name, event,
    request: { method, header, body, url: url.startsWith('http') || url.startsWith('{{') ? url : `{{baseUrl}}${url}` },
  });
}

const J = (o) => JSON.stringify(o);
const sortDays = 'const days = (json.tripDays || []).slice().sort((a, b) => a.dayNumber - b.dayNumber);';

// =====================================================================================
mod('0. Chuẩn bị');
// =====================================================================================
r('[Chuẩn bị] Xóa hộp thư giả lập', 'DELETE', '{{mailUrl}}/messages', { test: 'status(204);' });
for (const [tok, idVar, email] of [
  ['tokA', 'idA', 'user.a@example.com'], ['tokB', 'idB', 'user.b@example.com'], ['tokC', 'idC', 'user.c@example.com'],
  ['tokD', 'idD', 'user.d@example.com'], ['tokE', 'idE', 'user.e@example.com'], ['tokM1', 'idM1', 'mod.1@example.com'],
  ['tokM2', 'idM2', 'mod.2@example.com'], ['tokAdmin', 'idAdmin', 'admin.1@example.com'],
]) {
  r(`[Chuẩn bị] Đăng nhập ${email}`, 'POST', '/api/auth/login', {
    body: { email, password: '{{password}}' },
    test: `status(200); S('${tok}', json.token); S('${idVar}', json.id);`,
  });
}
r('[Chuẩn bị] Lấy id tài khoản bị khóa', 'GET', '/api/users/locked_1', { test: 'status(200); S("idLocked", json.id);' });

// =====================================================================================
mod('AUTH');
// =====================================================================================
sub('1. Đăng ký');
r('TC-AUTH-001: Đăng ký qua API với dữ liệu hợp lệ', 'POST', '/api/auth/register', {
  pre: 'S("ts", String(Date.now()));',
  body: '{"email":"new.user+{{ts}}@test.com","fullName":"Người dùng mới","password":"Passw0rd!"}',
  test: `status(200);
check('trả message, email, expiresInMinutes, resendAfterSeconds', () => pm.expect(json).to.include.keys('message', 'email', 'expiresInMinutes', 'resendAfterSeconds'));
check('không chứa mật khẩu', () => { pm.expect(raw).to.not.include('Passw0rd!'); pm.expect(raw.toLowerCase()).to.not.include('password'); });
check('phản hồi dưới 3 giây (hồi quy BUG-1)', () => pm.expect(pm.response.responseTime).to.be.below(3000));`,
});
r('TC-AUTH-003: Đăng ký thiếu email', 'POST', '/api/auth/register', {
  body: { fullName: 'Thiếu email', password: 'Passw0rd!' }, test: 'status(400); contains("Lỗi: Vui lòng nhập email");',
});
r('TC-AUTH-004: Đăng ký với email có dấu chấm và dấu cộng', 'POST', '/api/auth/register', {
  body: '{"email":"a.b+{{ts}}@test.com","fullName":"A B","password":"Passw0rd!"}', test: 'status(200);',
});
r('TC-AUTH-005: Đăng ký bằng email đã xác minh', 'POST', '/api/auth/register', {
  body: { email: 'user.a@example.com', fullName: 'Trùng', password: 'Passw0rd!' },
  test: 'status(400); contains("Lỗi: Email đã được sử dụng");',
});
r('TC-AUTH-010: Đăng ký với mật khẩu rỗng', 'POST', '/api/auth/register', {
  body: '{"email":"empty.pw+{{ts}}@test.com","fullName":"Rỗng","password":""}',
  test: 'status(400);',
});

sub('2. Đăng nhập');
r('TC-AUTH-016: Đăng nhập qua API với thông tin đúng', 'POST', '/api/auth/login', {
  body: { email: 'user.a@example.com', password: '{{password}}' },
  test: `status(200);
check('có token, id, email, fullName, role', () => pm.expect(json).to.include.keys('token', 'id', 'email', 'fullName', 'role'));
check('không có mật khẩu', () => { pm.expect(json).to.not.have.property('password'); pm.expect(json).to.not.have.property('passwordHash'); });`,
});
r('TC-AUTH-018: Đăng nhập sai mật khẩu', 'POST', '/api/auth/login', {
  body: { email: 'user.a@example.com', password: 'SaiMatKhau1!' },
  test: 'status(400); contains("Lỗi: Email hoặc mật khẩu không chính xác"); S("badLoginBody", raw);',
});
r('TC-AUTH-019: Đăng nhập bằng email chưa đăng ký', 'POST', '/api/auth/login', {
  body: '{"email":"ghost+{{ts}}@test.com","password":"Passw0rd!"}',
  test: 'status(400); check("cùng thông báo với TC-AUTH-018", () => pm.expect(raw).to.eql(E("badLoginBody")));',
});
r('TC-AUTH-020: Nhập sai rồi nhập đúng thì đăng nhập được', 'POST', '/api/auth/login', {
  pre: 'api("POST", "/api/auth/login", null, { email: "user.a@example.com", password: "SaiLan1!" }, () => {});',
  body: { email: 'user.a@example.com', password: '{{password}}' },
  test: 'status(200); check("có token", () => pm.expect(json.token).to.be.a("string").and.not.empty);',
});
r('TC-AUTH-035: Đăng nhập để trống mật khẩu', 'POST', '/api/auth/login', {
  body: { email: 'user.a@example.com', password: '' }, test: 'status(400); notContains("token");',
});

sub('3. Tài khoản bị khóa');
r('TC-AUTH-021: Đăng nhập bằng tài khoản bị khóa', 'POST', '/api/auth/login', {
  body: { email: 'locked.1@example.com', password: '{{password}}' },
  test: 'status(400); contains("Tài khoản của bạn đã bị khóa. Lý do: Vi phạm quy định cộng đồng"); notContains("token");',
});
r('[Chuẩn bị] Admin mở khóa locked_1', 'PATCH', '/api/admin/users/{{idLocked}}/status', {
  auth: 'tokAdmin', body: { status: 'ACTIVE', reason: null }, test: 'status(200);',
});
r('TC-AUTH-022: Tài khoản được mở khóa đăng nhập lại', 'POST', '/api/auth/login', {
  body: { email: 'locked.1@example.com', password: '{{password}}' },
  test: 'status(200); check("có token", () => pm.expect(json.token).to.be.a("string")); S("tokLocked", json.token);',
});
r('[Chuẩn bị] Admin khóa lại locked_1 kèm lý do', 'PATCH', '/api/admin/users/{{idLocked}}/status', {
  auth: 'tokAdmin', body: { status: 'LOCKED', reason: 'Spam lặp lại' }, test: 'status(200);',
});
r('TC-AUTH-037: Dùng token cũ sau khi tài khoản bị khóa', 'GET', '/api/users/profile', {
  auth: 'tokLocked',
  test: 'status(403); check("code ACCOUNT_LOCKED", () => pm.expect(json.code).to.eql("ACCOUNT_LOCKED")); contains("Spam lặp lại");',
});

sub('4. Xác thực JWT');
r('TC-AUTH-026: Gọi API cần đăng nhập với token hợp lệ', 'GET', '/api/users/profile', {
  auth: 'tokA', test: 'status(200); check("hồ sơ của user_a", () => pm.expect(json.email).to.eql("user.a@example.com"));',
});
r('TC-AUTH-027: Gọi API cần đăng nhập không có token', 'GET', '/api/users/profile', { test: 'status(401);' });
r('TC-AUTH-028: Token bị sửa chữ ký', 'GET', '/api/users/profile', {
  pre: `const t = E('tokA'); const last = t.charAt(t.length - 2);
S('tokTampered', t.slice(0, -2) + (last === 'A' ? 'B' : 'A') + t.slice(-1));`,
  auth: 'tokTampered', test: 'status(401); contains("Token không hợp lệ hoặc đã hết hạn.");',
});

sub('5. Hồ sơ');
r('TC-AUTH-011: Đổi username hợp lệ trong hồ sơ', 'PUT', '/api/users/profile', {
  auth: 'tokA', pre: 'S("newUsername", "ua" + String(Date.now()).slice(-6));',
  body: { fullName: 'Người dùng A', username: '{{newUsername}}' },
  test: `status(200);
api('GET', '/api/users/profile', 'tokA', undefined, (res) => check('GET hồ sơ thấy username mới', () => pm.expect(res.json().username).to.eql(E('newUsername'))));`,
});
r('TC-AUTH-012: Đổi username có khoảng trắng', 'PUT', '/api/users/profile', {
  auth: 'tokA', body: { fullName: 'Người dùng A', username: 'user a' },
  test: `status(400);
api('GET', '/api/users/profile', 'tokA', undefined, (res) => check('username không đổi', () => pm.expect(res.json().username).to.eql(E('newUsername'))));`,
});
r('TC-AUTH-013: Đổi username trùng người khác nhưng khác hoa thường', 'PUT', '/api/users/profile', {
  auth: 'tokA', body: { fullName: 'Người dùng A', username: 'USER_B' },
  test: 'status(400); contains("Username này đã có người sử dụng");',
});
r('TC-AUTH-014: Username ngắn hơn tối thiểu 1 ký tự', 'PUT', '/api/users/profile', {
  auth: 'tokA', body: { fullName: 'Người dùng A', username: 'ab' }, test: 'status(400);',
});
r('TC-AUTH-015: Username dài hơn tối đa 1 ký tự', 'PUT', '/api/users/profile', {
  auth: 'tokA', body: { fullName: 'Người dùng A', username: 'abcdefghijk' }, test: 'status(400);',
});
r('TC-AUTH-032: Sửa họ tên của chính mình', 'PUT', '/api/users/profile', {
  auth: 'tokA', body: { fullName: 'Người dùng A (đã sửa)', username: '{{newUsername}}' },
  test: `status(200); contains("Cập nhật thông tin thành công");
api('GET', '/api/users/profile', 'tokA', undefined, (res) => check('GET hồ sơ thấy tên mới', () => pm.expect(res.json().fullName).to.eql('Người dùng A (đã sửa)')));`,
});
r('TC-AUTH-033: Sửa hồ sơ khi không có token', 'PUT', '/api/users/profile', {
  body: { fullName: 'Hacker' }, test: 'status(401);',
});
r('TC-AUTH-034: Hồ sơ trả về không lộ dữ liệu nhạy cảm', 'GET', '/api/users/profile', {
  auth: 'tokA',
  test: `status(200);
check('hồ sơ của mình không có mật khẩu', () => { pm.expect(raw.toLowerCase()).to.not.include('password'); pm.expect(raw).to.not.include('$2'); });
api('GET', '/api/users/user_b', 'tokA', undefined, (res) => {
  check('hồ sơ user_b: 200', () => pm.expect(res.code).to.eql(200));
  check('hồ sơ user_b không có email', () => { pm.expect(res.text()).to.not.include('user.b@example.com'); pm.expect(res.json()).to.not.have.property('email'); });
});`,
});

sub('6. Xác minh email');
r('[Chuẩn bị] Đăng ký tài khoản chưa xác minh', 'POST', '/api/auth/register', {
  body: '{"email":"unverified+{{ts}}@test.com","fullName":"Chưa xác minh","password":"Passw0rd!"}',
  test: 'status(200); S("unverifiedEmail", json.email);',
});
r('TC-AUTH-038: Đăng nhập tài khoản chưa xác minh email', 'POST', '/api/auth/login', {
  body: '{"email":"{{unverifiedEmail}}","password":"Passw0rd!"}',
  test: `status(403);
check('có code và email để chuyển sang nhập mã', () => { pm.expect(json.code).to.eql('EMAIL_NOT_VERIFIED'); pm.expect(json.email).to.eql(E('unverifiedEmail')); });
notContains('token');`,
});
r('TC-AUTH-040: Nhập sai mã xác minh', 'POST', '/api/auth/verify-email', {
  body: '{"email":"{{unverifiedEmail}}","code":"000000"}',
  test: `status(400);
api('POST', '/api/auth/login', null, { email: E('unverifiedEmail'), password: 'Passw0rd!' }, (res) => check('tài khoản vẫn chưa xác minh', () => pm.expect(res.code).to.eql(403)));`,
});
r('TC-AUTH-041: Gửi lại mã khi chưa đủ 60 giây', 'POST', '/api/auth/resend-verification', {
  body: '{"email":"{{unverifiedEmail}}"}', test: 'status(400); contains("giây rồi gửi lại");',
});
r('TC-AUTH-042: Gửi lại mã cho email đã xác minh', 'POST', '/api/auth/resend-verification', {
  body: { email: 'user.a@example.com' }, test: 'status(400); contains("Email này đã được xác minh");',
});

sub('7. Quên mật khẩu');
r('TC-AUTH-043: Quên mật khẩu với email đã đăng ký', 'POST', '/api/auth/forgot-password?email=user.a@example.com', {
  test: `status(200); contains("Nếu email đã đăng ký"); S("forgotBody", raw);
mail('user.a@example.com', (list) => check('email đặt lại được gửi (có link reset-password?token=)',
  () => pm.expect(list.map((m) => m.text).join('\\n')).to.include('/reset-password?token=')));`,
});
r('TC-AUTH-044: Quên mật khẩu với email chưa đăng ký', 'POST', '/api/auth/forgot-password?email=ghost.{{ts}}@test.com', {
  test: 'status(200); check("cùng câu với TC-AUTH-043", () => pm.expect(raw).to.eql(E("forgotBody")));',
});
r('TC-AUTH-045: Đặt lại mật khẩu với token không hợp lệ', 'POST', '/api/auth/reset-password?token=token-khong-hop-le', {
  body: { newPassword: 'NewPassw0rd!' }, test: 'status(400); contains("Token không hợp lệ hoặc không tồn tại");',
});

sub('8. Đổi mật khẩu');
r('TC-AUTH-049: Yêu cầu đổi mật khẩu với mật khẩu cũ sai', 'POST', '/api/users/change-password/request', {
  auth: 'tokE', body: { oldPassword: 'SaiMatKhau1!', newPassword: 'NewPassw0rd!' },
  test: 'status(400); contains("Mật khẩu hiện tại không chính xác");',
});
r('TC-AUTH-050: Mật khẩu mới chỉ 7 ký tự', 'POST', '/api/users/change-password/request', {
  auth: 'tokE', body: { oldPassword: 'Passw0rd!', newPassword: 'Abc123!' }, test: 'status(400);',
});
r('[Chuẩn bị] Gửi yêu cầu đổi mật khẩu hợp lệ (user_e)', 'POST', '/api/users/change-password/request', {
  auth: 'tokE', body: { oldPassword: 'Passw0rd!', newPassword: 'NewPassw0rd!' }, test: 'status(200);',
});
r('TC-AUTH-051: Xác nhận đổi mật khẩu với mã sai', 'POST', '/api/users/change-password/confirm', {
  auth: 'tokE', body: { code: '000000' },
  test: `status(400);
api('POST', '/api/auth/login', null, { email: 'user.e@example.com', password: E('password') }, (res) => check('mật khẩu không đổi (đăng nhập bằng mật khẩu cũ được)', () => pm.expect(res.code).to.eql(200)));`,
});

sub('9. Google');
r('TC-AUTH-053: Đăng nhập Google với token không hợp lệ', 'POST', '/api/auth/google', {
  body: { token: 'chuoi-khong-hop-le' }, test: 'status(400); contains("Lỗi xác thực");',
});

// =====================================================================================
mod('TRIP');
// =====================================================================================
sub('1. Tạo chuyến đi');
r('TC-TRIP-001: Tạo chuyến đi hợp lệ qua API', 'POST', '/api/trips', {
  auth: 'tokA', body: { title: 'Da Lat 3N2D', destination: 'Đà Lạt', startDate: '2027-01-10', endDate: '2027-01-12', totalBudget: 5000000 },
  test: `status(200); S('T1', json.id);
${sortDays}
check('title đúng, memberCount = 1', () => { pm.expect(json.title).to.eql('Da Lat 3N2D'); pm.expect(json.memberCount).to.eql(1); });
check('tripDays có 3 ngày 10–12/01/2027', () => {
  pm.expect(days.map((d) => d.dayNumber)).to.eql([1, 2, 3]);
  pm.expect(days.map((d) => d.dayDate)).to.eql(['2027-01-10', '2027-01-11', '2027-01-12']);
});`,
});
r('TC-TRIP-003: Tạo chuyến đi khi chưa đăng nhập', 'POST', '/api/trips', {
  body: { title: 'Khách', startDate: '2027-01-10', endDate: '2027-01-12' }, test: 'status(401);',
});
r('TC-TRIP-007: Gửi isPublic = true nhưng không gửi visibility', 'POST', '/api/trips', {
  auth: 'tokA', body: { title: 'Riêng tư mặc định', destination: 'Huế', startDate: '2027-02-01', endDate: '2027-02-02', isPublic: true },
  test: 'status(200); check("visibility = PRIVATE, isPublic = false", () => { pm.expect(json.visibility).to.eql("PRIVATE"); pm.expect(json.isPublic).to.eql(false); });',
});
r('TC-TRIP-013: Chỉ chọn ngày bắt đầu', 'POST', '/api/trips', {
  auth: 'tokA', body: { title: 'Chỉ ngày đi', destination: 'Huế', startDate: '2027-01-10' },
  test: 'status(400); contains("Vui lòng chọn cả ngày bắt đầu và ngày kết thúc");',
});
r('TC-TRIP-014: Ngân sách âm', 'POST', '/api/trips', {
  auth: 'tokA', body: { title: 'Ngân sách âm', destination: 'Huế', startDate: '2027-01-10', endDate: '2027-01-11', totalBudget: -1 },
  test: 'status(400); contains("Ngân sách phải lớn hơn hoặc bằng 0");',
});
r('TC-TRIP-015: Ngân sách vượt 1.000.000.000.000', 'POST', '/api/trips', {
  auth: 'tokA', body: { title: 'Ngân sách lớn', destination: 'Huế', startDate: '2027-01-10', endDate: '2027-01-11', totalBudget: 1000000000001 },
  test: 'status(400); contains("Ngân sách quá lớn");',
});
r('TC-TRIP-016: Tên chuyến đi 256 ký tự', 'POST', '/api/trips', {
  auth: 'tokA', body: { title: 'a'.repeat(256), destination: 'Huế', startDate: '2027-01-10', endDate: '2027-01-11' },
  test: 'status(400); contains("Tên chuyến đi dài tối đa 255 ký tự");',
});
r('TC-TRIP-036: Điểm đến 256 ký tự (hồi quy BUG-9)', 'POST', '/api/trips', {
  auth: 'tokA', body: { title: 'Điểm đến quá dài', destination: 'a'.repeat(256), startDate: '2027-01-10', endDate: '2027-01-11' },
  test: 'status(400); contains("Điểm đến dài tối đa 255 ký tự"); notContains("Data too long"); notContains("SQL");',
});
r('TC-TRIP-017: Email bạn đồng hành sai định dạng', 'POST', '/api/trips', {
  auth: 'tokA', pre: 'api("GET", "/api/trips/my-trips", "tokA", undefined, (res) => S("myTripCount", res.json().length));',
  body: { title: 'Bạn đồng hành sai', destination: 'Huế', startDate: '2027-01-10', endDate: '2027-01-11', companionEmails: ['abc@'] },
  test: `status(400);
api('GET', '/api/trips/my-trips', 'tokA', undefined, (res) => check('không tạo chuyến đi', () => pm.expect(res.json().length).to.eql(Number(E('myTripCount')))));`,
});
r('TC-TRIP-018: Mời bạn đồng hành bằng email hợp lệ', 'POST', '/api/trips', {
  auth: 'tokA', body: { title: 'Có bạn đồng hành', destination: 'Huế', startDate: '2027-01-10', endDate: '2027-01-11', companionEmails: ['user.b@example.com'] },
  test: 'status(200); check("memberCount = 1 (user_b chỉ nhận lời mời)", () => pm.expect(json.memberCount).to.eql(1));',
});
r('[Chuẩn bị] user_b tạo T2 (PRIVATE)', 'POST', '/api/trips', {
  auth: 'tokB', body: { title: 'T2 của B', destination: 'Nha Trang', startDate: '2027-03-01', endDate: '2027-03-02' }, test: 'status(200); S("T2", json.id);',
});
r('[Chuẩn bị] user_b lấy liên kết chia sẻ T2', 'GET', '/api/trips/{{T2}}/share-links', {
  auth: 'tokB', test: 'status(200); S("T2editor", json.editorToken);',
});
r('[Chuẩn bị] user_a tham gia T2 với vai trò EDITOR', 'POST', '/api/share/join', {
  auth: 'tokA', body: '{"token":"{{T2editor}}"}', test: 'status(200);',
});
r('[Chuẩn bị] user_b tạo T3 (PRIVATE)', 'POST', '/api/trips', {
  auth: 'tokB', body: { title: 'T3 riêng của B', destination: 'Cần Thơ', startDate: '2027-03-05', endDate: '2027-03-06' }, test: 'status(200); S("T3", json.id);',
});
r('[Chuẩn bị] user_b tạo T4 (PUBLIC)', 'POST', '/api/trips', {
  auth: 'tokB', body: { title: 'T4 công khai của B', destination: 'Hội An', startDate: '2027-03-08', endDate: '2027-03-09', visibility: 'PUBLIC' }, test: 'status(200); S("T4", json.id);',
});

sub('2. Chuyến đi của tôi');
r('TC-TRIP-019: Danh sách gồm chuyến sở hữu và chuyến tham gia', 'GET', '/api/trips/my-trips', {
  auth: 'tokA',
  test: `status(200);
const t1 = json.find((t) => t.id === Number(E('T1'))); const t2 = json.find((t) => t.id === Number(E('T2')));
check('có T1 với myRole OWNER', () => pm.expect(t1 && t1.myRole).to.eql('OWNER'));
check('có T2 với myRole EDITOR', () => pm.expect(t2 && t2.myRole).to.eql('EDITOR'));
check('mỗi chuyến có placeCount', () => json.forEach((t) => pm.expect(t).to.have.property('placeCount')));`,
});
r('TC-TRIP-020: Không thấy chuyến của người khác mà mình không tham gia', 'GET', '/api/trips/my-trips', {
  auth: 'tokA', test: 'status(200); check("không có T3", () => pm.expect(json.map((t) => t.id)).to.not.include(Number(E("T3"))));',
});

sub('3. Chi tiết chuyến đi');
r('TC-TRIP-021: Chủ xem chi tiết chuyến đi', 'GET', '/api/trips/{{T1}}', {
  auth: 'tokA', test: `status(200);
check('tripDays theo thứ tự dayNumber', () => { const n = json.tripDays.map((d) => d.dayNumber); pm.expect(n).to.eql(n.slice().sort((a, b) => a - b)); });`,
});
r('TC-TRIP-022: Xem chuyến đi không tồn tại', 'GET', '/api/trips/999999', {
  auth: 'tokA', test: 'status(404); contains("Không tìm thấy chuyến đi");',
});
r('TC-TRIP-023: Người lạ xem chuyến đi PRIVATE', 'GET', '/api/trips/{{T3}}', {
  auth: 'tokA', test: 'status(403); contains("Bạn không có quyền xem chuyến đi này");',
});

sub('4. Xóa chuyến đi');
r('TC-TRIP-025: Chủ xóa chuyến đi', 'DELETE', '/api/trips/{{TDel}}', {
  auth: 'tokA',
  pre: 'api("POST", "/api/trips", "tokA", { title: "Để xóa", destination: "Huế", startDate: "2027-04-01", endDate: "2027-04-01" }, (res) => S("TDel", res.json().id));',
  test: `status(200); contains("Đã xóa chuyến đi");
api('GET', '/api/trips/' + E('TDel'), 'tokA', undefined, (res) => check('GET lại trả 404', () => pm.expect(res.code).to.eql(404)));`,
});
r('TC-TRIP-026: Thành viên không phải chủ xóa chuyến đi', 'DELETE', '/api/trips/{{T2}}', {
  auth: 'tokA',
  test: `status(400); contains("Chỉ chủ chuyến đi mới có quyền xóa chuyến đi này");
api('GET', '/api/trips/' + E('T2'), 'tokB', undefined, (res) => check('T2 vẫn còn', () => pm.expect(res.code).to.eql(200)));`,
});

sub('5. Quyền hiển thị');
r('TC-TRIP-028: Chủ đổi PRIVATE → PUBLIC', 'PATCH', '/api/trips/{{T1}}/visibility', {
  auth: 'tokA', body: { visibility: 'public' },
  test: `status(200); check('visibility = PUBLIC', () => pm.expect(json.visibility).to.eql('PUBLIC'));
api('GET', '/api/trips/' + E('T1'), 'tokA', undefined, (res) => check('isPublic = true, publicStatus = APPROVED', () => { pm.expect(res.json().isPublic).to.eql(true); pm.expect(res.json().publicStatus).to.eql('APPROVED'); }));`,
});
r('TC-TRIP-029: Giá trị quyền hiển thị không hợp lệ', 'PATCH', '/api/trips/{{T1}}/visibility', {
  auth: 'tokA', body: { visibility: 'SECRET' },
  test: `status(400); contains("Quyền hiển thị không hợp lệ");
api('GET', '/api/trips/' + E('T1'), 'tokA', undefined, (res) => check('quyền hiển thị không đổi', () => pm.expect(res.json().visibility).to.eql('PUBLIC')));`,
});
r('TC-TRIP-030: Người không phải chủ đổi quyền hiển thị', 'PATCH', '/api/trips/{{T2}}/visibility', {
  auth: 'tokA', body: { visibility: 'PUBLIC' }, test: 'status(400); contains("Chỉ chủ chuyến đi mới có quyền đổi quyền hiển thị");',
});
r('TC-TRIP-033: Đổi PUBLIC → PRIVATE thì người lạ bị chặn', 'PATCH', '/api/trips/{{T1}}/visibility', {
  auth: 'tokA', body: { visibility: 'PRIVATE' },
  pre: 'api("GET", "/api/trips/" + E("T1"), "tokB", undefined, (res) => S("t1BeforeCode", res.code));',
  test: `status(200);
check('trước khi đổi user_b xem được (200)', () => pm.expect(Number(E('t1BeforeCode'))).to.eql(200));
api('GET', '/api/trips/' + E('T1'), 'tokB', undefined, (res) => check('sau khi đổi user_b bị chặn 403', () => pm.expect(res.code).to.eql(403)));`,
});
r('TC-TRIP-034: Trang cá nhân chỉ hiện chuyến được phép xem', 'GET', '/api/trips/user/user_b', {
  auth: 'tokD',
  test: `status(200);
check('người lạ (user_d) chỉ thấy chuyến PUBLIC (T4)', () => pm.expect(json.map((t) => t.id)).to.eql([Number(E('T4'))]));
api('GET', '/api/trips/user/user_b', 'tokA', undefined, (res) => check('thành viên T2 (user_a) thấy T4 và T2, không thấy T3', () => {
  const ids = res.json().map((t) => t.id);
  pm.expect(ids).to.include.members([Number(E('T4')), Number(E('T2'))]); pm.expect(ids).to.not.include(Number(E('T3')));
}));
api('GET', '/api/trips/user/user_b', null, undefined, (res) => check('khách chỉ thấy T4', () => pm.expect(res.json().map((t) => t.id)).to.eql([Number(E('T4'))])));`,
});

// =====================================================================================
mod('ITIN');
// =====================================================================================
const dayOf = (tripVar, n, outVar) => `api('GET', '/api/trips/' + E('${tripVar}'), 'tokA', undefined, (res) => {
  const d = res.json().tripDays.find((x) => x.dayNumber === ${n}); S('${outVar}', d && d.id); });`;
sub('1. Kéo dài chuyến đi');
r('[Chuẩn bị] user_a tạo chuyến T (10–12/01/2027)', 'POST', '/api/trips', {
  auth: 'tokA', body: { title: 'Lịch trình T', destination: 'Đà Lạt', startDate: '2027-01-10', endDate: '2027-01-12' },
  test: `status(200); S('T', json.id);
${sortDays} S('N1', days[0].id); S('N2', days[1].id); S('N3', days[2].id);`,
});
r('[Chuẩn bị] Lấy liên kết chia sẻ của T', 'GET', '/api/trips/{{T}}/share-links', { auth: 'tokA', test: 'status(200); S("Tviewer", json.viewerToken);' });
r('[Chuẩn bị] user_c tham gia T với vai trò VIEWER', 'POST', '/api/share/join', {
  auth: 'tokC', body: '{"token":"{{Tviewer}}"}', test: 'status(200); check("VIEWER", () => pm.expect(json.role).to.eql("VIEWER"));',
});
r('TC-ITIN-014: Thêm điểm đến tự nhập', 'POST', '/api/trips/days/{{N1}}/destinations', {
  auth: 'tokA', body: { placeName: 'Hồ Xuân Hương', latitude: 11.9416, longitude: 108.4419 },
  test: `status(200); S('A', json.id);
check('placeName đúng, orderIndex = 0', () => { pm.expect(json.placeName).to.eql('Hồ Xuân Hương'); pm.expect(json.orderIndex).to.eql(0); });
api('POST', '/api/trips/days/' + E('N1') + '/destinations', 'tokA', { placeName: 'Chợ Đà Lạt', latitude: 11.9431, longitude: 108.4370 }, (res) => {
  S('B', res.json().id); check('điểm thêm sau có orderIndex = 1', () => pm.expect(res.json().orderIndex).to.eql(1)); });`,
});
r('TC-ITIN-001: Kéo dài chuyến 3 ngày thành 4 ngày', 'PUT', '/api/trips/{{T}}', {
  auth: 'tokA', body: { startDate: '2027-01-10', endDate: '2027-01-13' },
  test: `status(200);
api('GET', '/api/trips/' + E('T'), 'tokA', undefined, (res) => {
  const days = res.json().tripDays.slice().sort((a, b) => a.dayNumber - b.dayNumber);
  check('4 ngày dayNumber 1–4', () => pm.expect(days.map((d) => d.dayNumber)).to.eql([1, 2, 3, 4]));
  check('ngày 4 = 2027-01-13 và trống', () => { pm.expect(days[3].dayDate).to.eql('2027-01-13'); pm.expect(days[3].destinations || []).to.have.length(0); });
  check('điểm đến ngày 1 vẫn còn', () => pm.expect(days[0].destinations.map((x) => x.id)).to.include(Number(E('A'))));
  S('N4', days[3].id);
});`,
});
r('[Chuẩn bị] user_a tạo chuyến T2i (01–03/05/2027, chưa có điểm đến)', 'POST', '/api/trips', {
  auth: 'tokA', body: { title: 'Lịch trình T2i', destination: 'Phú Quốc', startDate: '2027-05-01', endDate: '2027-05-03' },
  test: `status(200); S('T2i', json.id); ${sortDays} S('T2iN1', days[0].id);`,
});
r('TC-ITIN-002: Kéo dài tới đúng 60 ngày', 'PUT', '/api/trips/{{T2i}}', {
  auth: 'tokA', body: { startDate: '2027-05-01', endDate: '2027-06-29' },
  test: `status(200);
api('GET', '/api/trips/' + E('T2i'), 'tokA', undefined, (res) => check('đúng 60 ngày', () => pm.expect(res.json().tripDays).to.have.length(60)));`,
});
r('TC-ITIN-003: Kéo dài tới 61 ngày', 'PUT', '/api/trips/{{T2i}}', {
  auth: 'tokA', body: { startDate: '2027-05-01', endDate: '2027-06-30' },
  test: `status(400); contains("Chuyến đi dài tối đa 60 ngày.");
api('GET', '/api/trips/' + E('T2i'), 'tokA', undefined, (res) => check('số ngày không đổi (60)', () => pm.expect(res.json().tripDays).to.have.length(60)));`,
});
r('TC-ITIN-004: Rút ngắn khi ngày bị bỏ còn điểm đến', 'PUT', '/api/trips/{{T}}', {
  auth: 'tokA', body: { startDate: '2027-01-10', endDate: '2027-01-12' },
  pre: 'api("POST", "/api/trips/days/" + E("N4") + "/destinations", "tokA", { placeName: "Đồi chè Cầu Đất", latitude: 11.8, longitude: 108.55 }, (res) => S("D4", res.json().id));',
  test: `status(400); contains("vẫn còn địa điểm");
api('GET', '/api/trips/' + E('T'), 'tokA', undefined, (res) => check('số ngày không đổi (4)', () => pm.expect(res.json().tripDays).to.have.length(4)));`,
});
r('TC-ITIN-005: VIEWER kéo dài chuyến đi', 'PUT', '/api/trips/{{T}}', {
  auth: 'tokC', body: { startDate: '2027-01-10', endDate: '2027-01-15' },
  test: `status(403);
api('GET', '/api/trips/' + E('T'), 'tokA', undefined, (res) => check('số ngày không đổi (4)', () => pm.expect(res.json().tripDays).to.have.length(4)));`,
});

sub('2. API thêm ngày');
r('[Chuẩn bị] user_a tạo chuyến T3i (10–12/01/2027)', 'POST', '/api/trips', {
  auth: 'tokA', body: { title: 'Lịch trình T3i', destination: 'Sa Pa', startDate: '2027-01-10', endDate: '2027-01-12' }, test: 'status(200); S("T3i", json.id);',
});
r('TC-ITIN-007: OWNER thêm ngày kế tiếp qua API', 'POST', '/api/trips/{{T3i}}/days?dayNumber=4&dayDate=2027-01-13', {
  auth: 'tokA',
  test: `status(200); check('dayNumber = 4', () => pm.expect(json.dayNumber).to.eql(4));
api('GET', '/api/trips/' + E('T3i'), 'tokA', undefined, (res) => check('chi tiết có 4 ngày', () => pm.expect(res.json().tripDays).to.have.length(4)));`,
});
r('TC-ITIN-008: VIEWER thêm ngày', 'POST', '/api/trips/{{T}}/days?dayNumber=5', {
  auth: 'tokC', test: 'status(403); contains("Bạn chỉ có quyền xem chuyến đi này");',
});
r('TC-ITIN-009: Người ngoài thêm ngày', 'POST', '/api/trips/{{T}}/days?dayNumber=5', {
  auth: 'tokD', test: 'status(403); contains("Bạn không phải thành viên");',
});
r('TC-ITIN-010: Thêm ngày vào chuyến không tồn tại', 'POST', '/api/trips/999999/days?dayNumber=1', {
  auth: 'tokA', test: 'status(404); contains("Không tìm thấy chuyến đi");',
});

sub('3. Thêm điểm đến');
r('TC-ITIN-016: Thiếu tên điểm đến', 'POST', '/api/trips/days/{{N2}}/destinations', {
  auth: 'tokA', body: { placeName: '  ' }, test: 'status(400); contains("Tên địa điểm không được để trống");',
});
r('TC-ITIN-017: VIEWER thêm điểm đến', 'POST', '/api/trips/days/{{N2}}/destinations', {
  auth: 'tokC', body: { placeName: 'Của VIEWER', latitude: 11.9, longitude: 108.4 },
  test: `status(403);
api('GET', '/api/trips/' + E('T'), 'tokA', undefined, (res) => check('không tạo điểm đến', () => pm.expect(JSON.stringify(res.json())).to.not.include('Của VIEWER')));`,
});
r('TC-ITIN-018: Thêm vào ngày không tồn tại', 'POST', '/api/trips/days/999999/destinations', {
  auth: 'tokA', body: { placeName: 'X', latitude: 11.9, longitude: 108.4 }, test: 'status(404); contains("Không tìm thấy ngày trong lịch trình");',
});
r('TC-ITIN-019: Thêm điểm đến khi chưa đăng nhập', 'POST', '/api/trips/days/{{N2}}/destinations', {
  body: { placeName: 'Khách' }, test: 'status(401);',
});
r('TC-ITIN-024: Chỉ nhập vĩ độ', 'POST', '/api/trips/days/{{N2}}/destinations', {
  auth: 'tokA', body: { placeName: 'Thiếu kinh độ', latitude: 11.94 }, test: 'status(400); contains("Latitude và longitude phải được nhập cùng nhau");',
});
r('TC-ITIN-049: Loại địa điểm dài 31 ký tự (hồi quy BUG-8, phát hiện bởi ZAP)', 'POST', '/api/trips/days/{{N2}}/destinations', {
  auth: 'tokA', body: { placeName: 'Loại sai', latitude: 11.94, longitude: 108.45, itemType: 'A'.repeat(31) },
  test: `status(400); contains("Loại địa điểm không hợp lệ"); notContains("Data too long"); notContains("SQL");`,
});
r('TC-ITIN-051: Tên địa điểm tự nhập 256 ký tự (hồi quy BUG-9)', 'POST', '/api/trips/days/{{N2}}/destinations', {
  auth: 'tokA', body: { placeName: 'a'.repeat(256), latitude: 11.94, longitude: 108.45 },
  test: `status(400); contains("Tên địa điểm dài tối đa 255 ký tự"); notContains("Data too long"); notContains("SQL");`,
});
r('TC-ITIN-025: Giờ kết thúc bằng giờ bắt đầu', 'POST', '/api/trips/days/{{N2}}/destinations', {
  auth: 'tokA', body: { placeName: 'Giờ sai', latitude: 11.9, longitude: 108.4, startTime: '10:00', endTime: '10:00' },
  test: 'status(400); contains("Giờ kết thúc phải sau giờ bắt đầu");',
});
r('TC-ITIN-028: Chi phí âm', 'POST', '/api/trips/days/{{N2}}/destinations', {
  auth: 'tokA', body: { placeName: 'Chi phí âm', latitude: 11.9, longitude: 108.4, estimatedCost: -1 },
  test: 'status(400); contains("Chi phí ước tính không hợp lệ");',
});

sub('4. Sửa và xóa điểm đến');
const destOf = (tripVar, destVar) => `(res) => { const all = []; res.json().tripDays.forEach((d) => (d.destinations || []).forEach((x) => all.push(Object.assign({ dayId: d.id }, x)))); return all.find((x) => x.id === Number(E('${destVar}'))); }`;
r('TC-ITIN-032: Sửa ghi chú điểm đến', 'PATCH', '/api/trips/days/destinations/{{A}}', {
  auth: 'tokA', body: { field: 'note', value: 'Mang áo ấm' },
  test: `status(200); contains("Cập nhật thành công");
api('GET', '/api/trips/' + E('T'), 'tokA', undefined, (res) => { const d = (${destOf('T', 'A')})(res); check('chi tiết thấy note mới', () => pm.expect(d.note).to.eql('Mang áo ấm')); });`,
});
r('TC-ITIN-033: Sửa khung giờ', 'PATCH', '/api/trips/days/destinations/{{A}}', {
  auth: 'tokA', body: { field: 'time', value: '08:00 - 10:00' },
  test: `status(200);
api('GET', '/api/trips/' + E('T'), 'tokA', undefined, (res) => { const d = (${destOf('T', 'A')})(res); check('timeRange = 08:00 - 10:00', () => pm.expect(d.timeRange).to.eql('08:00 - 10:00')); });`,
});
r('TC-ITIN-036: Sửa trường không hỗ trợ', 'PATCH', '/api/trips/days/destinations/{{A}}', {
  auth: 'tokA', body: { field: 'owner', value: 1 }, test: 'status(400); contains("Trường cần cập nhật không hợp lệ");',
});
r('TC-ITIN-038: VIEWER sửa điểm đến', 'PATCH', '/api/trips/days/destinations/{{A}}', {
  auth: 'tokC', body: { field: 'note', value: 'VIEWER sửa' },
  test: `status(403);
api('GET', '/api/trips/' + E('T'), 'tokA', undefined, (res) => { const d = (${destOf('T', 'A')})(res); check('note không đổi', () => pm.expect(d.note).to.eql('Mang áo ấm')); });`,
});
r('TC-ITIN-040: VIEWER xóa điểm đến', 'DELETE', '/api/trips/days/destinations/{{D4}}', {
  auth: 'tokC',
  test: `status(403);
api('GET', '/api/trips/' + E('T'), 'tokA', undefined, (res) => check('điểm đến vẫn còn', () => pm.expect((${destOf('T', 'D4')})(res)).to.not.be.undefined));`,
});
r('TC-ITIN-039: Xóa điểm đến', 'DELETE', '/api/trips/days/destinations/{{D4}}', {
  auth: 'tokA',
  test: `status(200); contains("Đã xóa địa điểm khỏi lịch trình");
api('GET', '/api/trips/' + E('T'), 'tokA', undefined, (res) => check('chi tiết không còn điểm đến', () => pm.expect((${destOf('T', 'D4')})(res)).to.be.undefined));`,
});

sub('5. Sắp xếp lịch trình');
const dayList = (dayVar) => `(res) => { const d = res.json().tripDays.find((x) => x.id === Number(E('${dayVar}'))); return (d.destinations || []).slice().sort((a, b) => a.orderIndex - b.orderIndex).map((x) => x.id); }`;
r('TC-ITIN-042: Đổi thứ tự trong ngày', 'PUT', '/api/trips/days/order', {
  auth: 'tokA', body: '{"days":[{"dayId":{{N1}},"destinationIds":[{{B}},{{A}}]}]}',
  test: `status(200);
api('GET', '/api/trips/' + E('T'), 'tokA', undefined, (res) => check('ngày 1: B trước A', () => pm.expect((${dayList('N1')})(res)).to.eql([Number(E('B')), Number(E('A'))])));`,
});
r('TC-ITIN-043: Chuyển điểm đến sang ngày khác', 'PUT', '/api/trips/days/order', {
  auth: 'tokA', body: '{"days":[{"dayId":{{N1}},"destinationIds":[{{B}}]},{"dayId":{{N2}},"destinationIds":[{{A}}]}]}',
  test: `status(200);
api('GET', '/api/trips/' + E('T'), 'tokA', undefined, (res) => {
  check('A thuộc ngày 2', () => pm.expect((${dayList('N2')})(res)).to.include(Number(E('A'))));
  check('B ở ngày 1', () => pm.expect((${dayList('N1')})(res)).to.eql([Number(E('B'))]));
});`,
});
r('TC-ITIN-045: Danh sách trùng id', 'PUT', '/api/trips/days/order', {
  auth: 'tokA', body: '{"days":[{"dayId":{{N2}},"destinationIds":[{{A}},{{A}}]}]}',
  test: `status(400); contains("Danh sách địa điểm bị trùng");
api('GET', '/api/trips/' + E('T'), 'tokA', undefined, (res) => check('thứ tự không đổi', () => pm.expect((${dayList('N2')})(res)).to.eql([Number(E('A'))])));`,
});
r('TC-ITIN-046: Ngày thuộc chuyến khác', 'PUT', '/api/trips/days/order', {
  auth: 'tokA', body: '{"days":[{"dayId":{{N1}},"destinationIds":[{{B}}]},{"dayId":{{T2iN1}},"destinationIds":[]}]}',
  test: 'status(400); contains("Các ngày không thuộc cùng một chuyến đi");',
});
r('TC-ITIN-047: VIEWER sắp xếp lịch trình', 'PUT', '/api/trips/days/order', {
  auth: 'tokC', body: '{"days":[{"dayId":{{N1}},"destinationIds":[]},{"dayId":{{N2}},"destinationIds":[{{A}},{{B}}]}]}',
  test: `status(403);
api('GET', '/api/trips/' + E('T'), 'tokA', undefined, (res) => check('thứ tự không đổi', () => pm.expect((${dayList('N1')})(res)).to.eql([Number(E('B'))])));`,
});

// =====================================================================================
mod('MEM');
// =====================================================================================
const memberCount = (tripVar, expected, label) => `api('GET', '/api/trips/' + E('${tripVar}'), 'tokA', undefined, (res) => check('${label}', () => pm.expect(res.json().memberCount).to.eql(${expected})));`;
sub('1. Mời thành viên');
r('[Chuẩn bị] user_a tạo chuyến M (PRIVATE)', 'POST', '/api/trips', {
  auth: 'tokA', body: { title: 'Chuyến đi nhóm M', destination: 'Vũng Tàu', startDate: '2027-07-01', endDate: '2027-07-02' }, test: 'status(200); S("M", json.id);',
});
r('TC-MEM-001: Chủ mời thành viên bằng email', 'POST', '/api/trips/{{M}}/invitations', {
  auth: 'tokA', body: { emails: ['user.b@example.com'], role: 'EDITOR' },
  test: `status(200);
check('invited[0] PENDING, EDITOR', () => { pm.expect(json.invited[0].status).to.eql('PENDING'); pm.expect(json.invited[0].role).to.eql('EDITOR'); });
S('invB', json.invited[0].id);
${memberCount('M', 1, 'memberCount của M vẫn = 1')}`,
});
r('TC-MEM-002: Mời lại người đang có lời mời chờ', 'POST', '/api/trips/{{M}}/invitations', {
  auth: 'tokA', body: { emails: ['user.b@example.com'], role: 'EDITOR' },
  test: 'status(200); check("skipped chứa email user_b, không tạo lời mời mới", () => { pm.expect(json.skipped).to.include("user.b@example.com"); pm.expect(json.invited).to.have.length(0); });',
});
r('TC-MEM-003: Email mời sai định dạng', 'POST', '/api/trips/{{M}}/invitations', {
  auth: 'tokA', body: { emails: ['abc@'], role: 'EDITOR' }, test: 'status(400); contains("Email không hợp lệ: abc@");',
});
r('TC-MEM-004: Vai trò mời không hợp lệ', 'POST', '/api/trips/{{M}}/invitations', {
  auth: 'tokA', body: { emails: ['user.c@example.com'], role: 'OWNER' }, test: 'status(400); contains("Quyền không hợp lệ (chỉ EDITOR hoặc VIEWER).");',
});
r('TC-MEM-005: Danh sách mời rỗng', 'POST', '/api/trips/{{M}}/invitations', {
  auth: 'tokA', body: { emails: [], role: 'EDITOR' }, test: 'status(400); contains("Vui lòng chọn ít nhất một người");',
});
r('[Chuẩn bị] Mời user_c (VIEWER), user_d, user_e (EDITOR)', 'POST', '/api/trips/{{M}}/invitations', {
  auth: 'tokA', pre: 'api("POST", "/api/trips/" + E("M") + "/invitations", "tokA", { emails: ["user.c@example.com"], role: "VIEWER" }, (res) => S("invC", res.json().invited[0].id));',
  body: { emails: ['user.d@example.com', 'user.e@example.com'], role: 'EDITOR' },
  test: `status(200);
S('invD', json.invited.find((i) => i.email === 'user.d@example.com').id);
S('invE', json.invited.find((i) => i.email === 'user.e@example.com').id);`,
});

sub('2. Quản lý lời mời');
r('TC-MEM-010: Chủ xem lời mời đang chờ', 'GET', '/api/trips/{{M}}/invitations', {
  auth: 'tokA', test: `status(200);
check('có email và trạng thái PENDING', () => { const b = json.find((i) => i.email === 'user.b@example.com'); pm.expect(b.status).to.eql('PENDING'); pm.expect(json.length).to.be.at.least(4); });`,
});
r('TC-MEM-011: Người ngoài xem lời mời của chuyến đi', 'GET', '/api/trips/{{M}}/invitations', { auth: 'tokD', test: 'status(403);' });
r('TC-MEM-013: Gửi lại lời mời ngay sau khi mời', 'POST', '/api/trips/{{M}}/invitations/{{invB}}/resend', {
  auth: 'tokA', test: 'status(429); contains("giây rồi gửi lại.");',
});

sub('3. Phản hồi lời mời');
r('TC-MEM-016: Xem lời mời gửi đến mình', 'GET', '/api/invitations/mine', {
  auth: 'tokB', test: 'status(200); check("có lời mời của M, role EDITOR", () => { const m = json.find((i) => i.tripId === Number(E("M"))); pm.expect(m.role).to.eql("EDITOR"); });',
});
r('TC-MEM-022: Xem trước lời mời bằng token khi chưa đăng nhập', 'GET', '{{baseUrl}}/api/invitations/preview/{{inviteTokenB}}', {
  // Thư gửi ở luồng nền: có thể chưa tới, và thư mời của chuyến khác (TRIP) có thể tới sau.
  // Vì vậy chờ tối đa 10 giây và chỉ lấy thư có đúng tên chuyến đi.
  pre: `const poll = (left) => pm.sendRequest(E('mailUrl') + '/messages?to=user.b%40example.com', (err, res) => {
  const text = (err ? [] : res.json()).filter((m) => (m.subject + m.text).includes('Chuyến đi nhóm M')).map((m) => m.text).join('\\n');
  const all = [...text.matchAll(/\\/invite\\/([A-Za-z0-9_-]+)/g)];
  if (all.length) S('inviteTokenB', all[all.length - 1][1]);
  else if (left > 0) setTimeout(() => poll(left - 1), 500);
  else S('inviteTokenB', 'khong-co-thu');
});
poll(20);`,
  test: `status(200);
check('có tên chuyến đi, vai trò', () => { pm.expect(json.tripTitle).to.eql('Chuyến đi nhóm M'); pm.expect(json.role).to.eql('EDITOR'); });
check('email dạng u***@example.com', () => pm.expect(json.maskedEmail).to.eql('u***@example.com'));`,
});
r('TC-MEM-023: Xem trước lời mời với token không tồn tại', 'GET', '/api/invitations/preview/khong-ton-tai', { test: 'status(404);' });
r('TC-MEM-017: Chấp nhận lời mời EDITOR', 'POST', '/api/invitations/{{invB}}/accept', {
  auth: 'tokB',
  test: `status(200); check('tripId = M, ACCEPTED', () => { pm.expect(json.tripId).to.eql(Number(E('M'))); pm.expect(json.status).to.eql('ACCEPTED'); });
api('GET', '/api/trips/' + E('M'), 'tokB', undefined, (res) => check('user_b xem được chi tiết M', () => pm.expect(res.code).to.eql(200)));
${memberCount('M', 2, 'memberCount = 2')}`,
});
r('TC-MEM-018: Chấp nhận lời mời VIEWER', 'POST', '/api/invitations/{{invC}}/accept', {
  auth: 'tokC',
  test: `status(200);
api('GET', '/api/trips/my-trips', 'tokC', undefined, (res) => check('my-trips của user_c có M với myRole VIEWER', () => pm.expect(res.json().find((t) => t.id === Number(E('M'))).myRole).to.eql('VIEWER')));
${memberCount('M', 2, 'memberCount không tăng (vẫn 2)')}`,
});
r('TC-MEM-019: Từ chối lời mời', 'POST', '/api/invitations/{{invE}}/decline', {
  auth: 'tokE',
  test: `status(200); check('status DECLINED', () => pm.expect(json.status).to.eql('DECLINED'));
api('GET', '/api/trips/' + E('M'), 'tokE', undefined, (res) => check('user_e xem M (PRIVATE) bị 403', () => pm.expect(res.code).to.eql(403)));`,
});
r('TC-MEM-020: Chấp nhận lời mời đã từ chối', 'POST', '/api/invitations/{{invE}}/accept', {
  auth: 'tokE', test: 'status(410); contains("Bạn đã từ chối lời mời này");',
});
r('TC-MEM-021: Chấp nhận lời mời gửi cho người khác', 'POST', '/api/invitations/{{invE}}/accept', {
  auth: 'tokD', test: 'status(404); contains("Lời mời không tồn tại.");',
});
r('TC-MEM-015: Người không phải chủ thu hồi lời mời', 'DELETE', '/api/trips/{{M}}/invitations/{{invD}}', {
  auth: 'tokB',
  test: `status(403);
api('GET', '/api/trips/' + E('M') + '/invitations', 'tokA', undefined, (res) => check('lời mời vẫn PENDING', () => pm.expect(res.json().find((i) => i.id === Number(E('invD'))).status).to.eql('PENDING')));`,
});
r('TC-MEM-012: Thu hồi lời mời rồi người được mời chấp nhận', 'DELETE', '/api/trips/{{M}}/invitations/{{invD}}', {
  auth: 'tokA',
  test: `status(204);
api('POST', '/api/invitations/' + E('invD') + '/accept', 'tokD', undefined, (res) => {
  check('chấp nhận bị 410', () => pm.expect(res.code).to.eql(410));
  check('"Lời mời này đã bị thu hồi."', () => pm.expect(res.text()).to.include('Lời mời này đã bị thu hồi.'));
  api('GET', '/api/trips/' + E('M'), 'tokD', undefined, (r2) => check('user_d không là thành viên', () => pm.expect(r2.code).to.eql(403)));
});`,
});
r('TC-MEM-009: EDITOR (không phải chủ) mời người khác', 'POST', '/api/trips/{{M}}/invitations', {
  auth: 'tokB', body: { emails: ['user.d@example.com'], role: 'EDITOR' }, test: 'status(403); contains("Chỉ chủ chuyến đi mới được quản lý lời mời.");',
});

sub('4. Liên kết chia sẻ');
r('[Chuẩn bị] user_a tạo chuyến S', 'POST', '/api/trips', {
  auth: 'tokA', body: { title: 'Chuyến đi chia sẻ S', destination: 'Quy Nhơn', startDate: '2027-08-01', endDate: '2027-08-02' }, test: 'status(200); S("S", json.id);',
});
r('TC-MEM-027: Chủ lấy liên kết chia sẻ', 'GET', '/api/trips/{{S}}/share-links', {
  auth: 'tokA',
  test: `status(200); S('Seditor', json.editorToken); S('Sviewer', json.viewerToken);
check('editorToken ≠ viewerToken', () => pm.expect(json.editorToken).to.not.eql(json.viewerToken));
api('GET', '/api/trips/' + E('S') + '/share-links', 'tokA', undefined, (res) => check('lần 2 trả đúng 2 token cũ', () => { pm.expect(res.json().editorToken).to.eql(E('Seditor')); pm.expect(res.json().viewerToken).to.eql(E('Sviewer')); }));`,
});
r('TC-MEM-028: Tạo lại liên kết VIEWER', 'POST', '/api/trips/{{S}}/share-links/viewer/reset', {
  auth: 'tokA',
  test: `status(200);
check('viewerToken mới, editorToken giữ nguyên', () => { pm.expect(json.viewerToken).to.not.eql(E('Sviewer')); pm.expect(json.editorToken).to.eql(E('Seditor')); });
api('GET', '/api/share/preview/' + E('Sviewer'), null, undefined, (res) => check('xem trước token cũ → 404', () => pm.expect(res.code).to.eql(404)));
S('Sviewer', json.viewerToken);`,
});
r('TC-MEM-029: Thành viên lấy liên kết chia sẻ', 'GET', '/api/trips/{{M}}/share-links', { auth: 'tokB', test: 'status(403); contains("Chỉ chủ chuyến đi");' });
r('TC-MEM-030: Tạo lại liên kết với vai trò không hợp lệ', 'POST', '/api/trips/{{S}}/share-links/ADMIN/reset', {
  auth: 'tokA', test: 'status(400); contains("Quyền không hợp lệ");',
});
r('TC-MEM-031: Lấy liên kết khi chưa đăng nhập', 'GET', '/api/trips/{{S}}/share-links', { test: 'status(401);' });

sub('5. Tham gia qua liên kết');
r('TC-MEM-032: Xem trước liên kết chia sẻ không cần đăng nhập', 'GET', '/api/share/preview/{{Sviewer}}', {
  test: 'status(200); check("title của S, role VIEWER, tên chủ chuyến đi", () => { pm.expect(json.tripTitle).to.eql("Chuyến đi chia sẻ S"); pm.expect(json.role).to.eql("VIEWER"); pm.expect(json.ownerName).to.be.a("string").and.not.empty; });',
});
r('TC-MEM-033: Tham gia bằng liên kết VIEWER', 'POST', '/api/share/join', {
  auth: 'tokC', body: '{"token":"{{Sviewer}}"}',
  test: `status(200); check('JOINED, VIEWER', () => { pm.expect(json.status).to.eql('JOINED'); pm.expect(json.role).to.eql('VIEWER'); });
api('GET', '/api/trips/' + E('S'), 'tokC', undefined, (res) => check('user_c GET chi tiết S → 200', () => pm.expect(res.code).to.eql(200)));`,
});
r('TC-MEM-034: Người tham gia chỉ xem sửa thông tin chuyến đi', 'PUT', '/api/trips/{{S}}', {
  auth: 'tokC', body: { title: 'Sửa' },
  test: `status(403); contains("Bạn chỉ có quyền xem");
api('GET', '/api/trips/' + E('S'), 'tokA', undefined, (res) => check('tên không đổi', () => pm.expect(res.json().title).to.eql('Chuyến đi chia sẻ S')));`,
});
r('TC-MEM-035: Tham gia lại bằng cùng liên kết', 'POST', '/api/share/join', {
  auth: 'tokC', body: '{"token":"{{Sviewer}}"}',
  test: `status(200); check('status = ALREADY', () => pm.expect(json.status).to.eql('ALREADY'));
api('GET', '/api/trips/' + E('S') + '/members', 'tokA', undefined, (res) => check('không có dòng trùng', () => pm.expect(res.json().filter((m) => m.userId === Number(E('idC')))).to.have.length(1)));`,
});
r('TC-MEM-036: VIEWER dùng liên kết EDITOR được nâng quyền', 'POST', '/api/share/join', {
  auth: 'tokC', body: '{"token":"{{Seditor}}"}',
  test: `status(200); check('role = EDITOR', () => pm.expect(json.role).to.eql('EDITOR'));
api('PUT', '/api/trips/' + E('S'), 'tokC', { title: 'Chuyến đi chia sẻ S' }, (res) => check('user_c sửa được thông tin S', () => pm.expect(res.code).to.eql(200)));`,
});
r('TC-MEM-037: EDITOR dùng liên kết VIEWER không bị hạ quyền', 'POST', '/api/share/join', {
  auth: 'tokC', body: '{"token":"{{Sviewer}}"}',
  test: 'status(200); check("ALREADY, role vẫn EDITOR", () => { pm.expect(json.status).to.eql("ALREADY"); pm.expect(json.role).to.eql("EDITOR"); });',
});
r('TC-MEM-038: Tham gia khi chưa đăng nhập', 'POST', '/api/share/join', { body: '{"token":"{{Sviewer}}"}', test: 'status(401);' });
r('TC-MEM-039: Tham gia bằng token sai', 'POST', '/api/share/join', {
  auth: 'tokD', body: { token: 'sai-token' }, test: 'status(404); contains("Link chia sẻ không tồn tại");',
});

sub('6. Quản lý thành viên');
r('TC-MEM-043: Thành viên xem danh sách thành viên', 'GET', '/api/trips/{{M}}/members', {
  auth: 'tokB',
  test: `status(200);
check('phần tử đầu là OWNER (user_a)', () => { pm.expect(json[0].role).to.eql('OWNER'); pm.expect(json[0].userId).to.eql(Number(E('idA'))); });
check('không phần tử nào có trường email', () => json.forEach((m) => pm.expect(m).to.not.have.property('email')));
S('memberB', json.find((m) => m.userId === Number(E('idB'))).memberId);`,
});
r('TC-MEM-044: Người ngoài xem danh sách thành viên', 'GET', '/api/trips/{{M}}/members', { auth: 'tokD', test: 'status(403);' });
r('TC-MEM-045: Chủ đổi EDITOR thành VIEWER', 'PATCH', '/api/trips/{{M}}/members/{{memberB}}', {
  auth: 'tokA', body: { role: 'VIEWER' },
  test: `status(200); check('role VIEWER', () => pm.expect(json.role).to.eql('VIEWER'));
api('PUT', '/api/trips/' + E('M'), 'tokB', { title: 'B sửa' }, (res) => check('user_b sửa → 403', () => pm.expect(res.code).to.eql(403)));`,
});
r('TC-MEM-046: Thành viên đổi vai trò người khác', 'PATCH', '/api/trips/{{M}}/members/{{memberB}}', {
  auth: 'tokC', body: { role: 'EDITOR' },
  test: `status(403);
api('GET', '/api/trips/' + E('M') + '/members', 'tokA', undefined, (res) => check('vai trò không đổi', () => pm.expect(res.json().find((m) => m.userId === Number(E('idB'))).role).to.eql('VIEWER')));`,
});
r('TC-MEM-047: Đổi vai trò thành OWNER', 'PATCH', '/api/trips/{{M}}/members/{{memberB}}', {
  auth: 'tokA', body: { role: 'OWNER' }, test: 'status(400); contains("Quyền không hợp lệ");',
});
r('TC-MEM-048: Chủ xóa thành viên', 'DELETE', '/api/trips/{{S}}/members/{{memberCinS}}', {
  auth: 'tokA',
  pre: 'api("GET", "/api/trips/" + E("S") + "/members", "tokA", undefined, (res) => S("memberCinS", res.json().find((m) => m.userId === Number(E("idC"))).memberId));',
  test: `status(204);
api('GET', '/api/trips/' + E('S'), 'tokC', undefined, (res) => check('user_c GET chi tiết S → 403', () => pm.expect(res.code).to.eql(403)));
api('GET', '/api/trips/' + E('S') + '/members', 'tokA', undefined, (res) => check('danh sách không còn user_c', () => pm.expect(res.json().map((m) => m.userId)).to.not.include(Number(E('idC')))));`,
});
r('TC-MEM-040: Thành viên đã bị xóa dùng lại liên kết', 'POST', '/api/share/join', {
  auth: 'tokC', body: '{"token":"{{Seditor}}"}', test: 'status(403); contains("Bạn đã bị chủ chuyến đi xóa");',
});
r('TC-MEM-051: Thành viên tự rời chuyến đi', 'POST', '/api/trips/{{M}}/leave', {
  auth: 'tokB',
  test: `status(204);
api('GET', '/api/trips/' + E('M') + '/members', 'tokA', undefined, (res) => check('danh sách không còn user_b', () => pm.expect(res.json().map((m) => m.userId)).to.not.include(Number(E('idB')))));`,
});
r('TC-MEM-052: Chủ rời chuyến đi', 'POST', '/api/trips/{{M}}/leave', {
  auth: 'tokA', test: 'status(400); contains("Chủ chuyến đi không thể rời chuyến đi");',
});

// =====================================================================================
mod('MOD');
// =====================================================================================
const postForm = (caption, visibility) => [
  { key: 'caption', value: caption, type: 'text' }, { key: 'visibility', value: visibility, type: 'text' }];
sub('1. Báo cáo');
r('[Chuẩn bị] user_a đăng bài P1 (PUBLIC)', 'POST', '/api/posts', {
  auth: 'tokA', form: postForm('Bài viết P1 – review homestay rẻ đẹp, liên hệ ngay để được giảm giá đặc biệt cho nhóm từ 5 người trở lên. Đây là phần mô tả dài để kiểm tra trích đoạn trong hàng đợi kiểm duyệt.', 'PUBLIC'),
  test: 'status(200); S("P1", json.id);',
});
r('[Chuẩn bị] user_a bình luận C1 vào P1', 'POST', '/api/posts/{{P1}}/comments', {
  auth: 'tokA', body: { content: 'Bình luận C1 của tác giả' }, test: 'status(200); S("C1", json.id);',
});
r('[Chuẩn bị] user_a đăng bài P2 (PRIVATE)', 'POST', '/api/posts', { auth: 'tokA', form: postForm('Bài riêng tư P2', 'PRIVATE'), test: 'status(200); S("P2", json.id);' });
r('[Chuẩn bị] mod_2 đăng bài P3 (PUBLIC)', 'POST', '/api/posts', { auth: 'tokM2', form: postForm('Bài của kiểm duyệt viên P3', 'PUBLIC'), test: 'status(200); S("P3", json.id);' });
r('TC-MOD-001: Báo cáo bài viết công khai', 'POST', '/api/reports', {
  auth: 'tokB', body: '{"targetType":"POST","targetId":{{P1}},"reasonCode":"SPAM"}', test: 'status(200); contains("Cảm ơn bạn");',
});
r('TC-MOD-002: Báo cáo bình luận, lý do viết thường', 'POST', '/api/reports', {
  auth: 'tokB', body: '{"targetType":"post_comment","targetId":{{C1}},"reasonCode":"harassment"}', test: 'status(200);',
});
r('TC-MOD-003: Lý do báo cáo không hợp lệ', 'POST', '/api/reports', {
  auth: 'tokC', body: '{"targetType":"POST","targetId":{{P1}},"reasonCode":"ABC"}', test: 'status(400); contains("Vui lòng chọn lý do báo cáo.");',
});
r('TC-MOD-004: Chọn OTHER nhưng không mô tả', 'POST', '/api/reports', {
  auth: 'tokC', body: '{"targetType":"POST","targetId":{{P1}},"reasonCode":"OTHER","details":""}', test: 'status(400); contains("Vui lòng mô tả lý do khi chọn");',
});
r('TC-MOD-007: Báo cáo khi chưa đăng nhập', 'POST', '/api/reports', {
  body: '{"targetType":"POST","targetId":{{P1}},"reasonCode":"SPAM"}', test: 'status(401);',
});
r('TC-MOD-009: Báo cáo bài viết của chính mình', 'POST', '/api/reports', {
  auth: 'tokA', body: '{"targetType":"POST","targetId":{{P1}},"reasonCode":"SPAM"}', test: 'status(400); contains("Bạn không thể báo cáo nội dung của chính mình.");',
});
r('TC-MOD-010: Báo cáo trùng', 'POST', '/api/reports', {
  auth: 'tokB', body: '{"targetType":"POST","targetId":{{P1}},"reasonCode":"SPAM"}', test: 'status(409); contains("Bạn đã báo cáo nội dung này rồi");',
});
r('TC-MOD-011: Báo cáo bài không tồn tại', 'POST', '/api/reports', {
  auth: 'tokB', body: { targetType: 'POST', targetId: 999999, reasonCode: 'SPAM' }, test: 'status(404);',
});
r('TC-MOD-012: Báo cáo bài riêng tư không xem được', 'POST', '/api/reports', {
  auth: 'tokB', body: '{"targetType":"POST","targetId":{{P2}},"reasonCode":"SPAM"}', test: 'status(404);',
});
r('TC-MOD-013: Loại nội dung không hỗ trợ', 'POST', '/api/reports', {
  auth: 'tokB', body: '{"targetType":"TRIP","targetId":{{P1}},"reasonCode":"SPAM"}', test: 'status(400); contains("Loại nội dung không được hỗ trợ");',
});
r('[Chuẩn bị] user_c báo cáo P1 (báo cáo thứ 2)', 'POST', '/api/reports', {
  auth: 'tokC', body: '{"targetType":"POST","targetId":{{P1}},"reasonCode":"SPAM"}', test: 'status(200);',
});

sub('2. Hàng đợi');
r('TC-MOD-018: Kiểm duyệt viên xem hàng đợi', 'GET', '/api/moderation/queue', {
  auth: 'tokM1',
  test: `status(200);
const item = json.items.find((i) => i.targetType === 'POST' && i.targetId === Number(E('P1')));
check('mục P1 có reportCount = 2', () => pm.expect(item.reportCount).to.eql(2));
check('reasons có SPAM, có excerpt và author', () => { pm.expect(item.reasons).to.have.property('SPAM'); pm.expect(item.excerpt).to.be.a('string').and.not.empty; pm.expect(item.author.id).to.eql(Number(E('idA'))); });`,
});
r('TC-MOD-019: Người dùng thường xem hàng đợi', 'GET', '/api/moderation/queue', { auth: 'tokA', test: 'status(403);' });
r('TC-MOD-020: Khách xem hàng đợi', 'GET', '/api/moderation/queue', { test: 'status(401);' });
r('TC-MOD-021: Lọc hàng đợi theo bình luận', 'GET', '/api/moderation/queue?type=post_comment', {
  auth: 'tokM1', test: 'status(200); check("mọi mục có targetType = POST_COMMENT", () => { pm.expect(json.items.length).to.be.above(0); json.items.forEach((i) => pm.expect(i.targetType).to.eql("POST_COMMENT")); });',
});
r('TC-MOD-022: Kích thước trang vượt tối đa', 'GET', '/api/moderation/queue?size=100', {
  auth: 'tokM1', test: 'status(200); check("size trả về = 50", () => pm.expect(json.size).to.eql(50));',
});
r('TC-MOD-024: Thống kê kiểm duyệt', 'GET', '/api/moderation/stats', {
  auth: 'tokM1', test: 'status(200); check("pendingContents ≥ 1; có POST, POST_COMMENT, PLACE_REVIEW", () => { pm.expect(json.pendingContents).to.be.at.least(1); pm.expect(json.pendingByType).to.include.keys("POST", "POST_COMMENT", "PLACE_REVIEW"); });',
});
r('TC-MOD-025: Lọc theo loại không hợp lệ', 'GET', '/api/moderation/queue?type=ABC', { auth: 'tokM1', test: 'status(400);' });

sub('3. Ẩn nội dung');
r('TC-MOD-027: Kiểm duyệt viên ẩn bài viết', 'POST', '/api/moderation/targets/POST/{{P1}}/hide', {
  auth: 'tokM1', body: { reason: 'Spam quảng cáo' },
  test: 'status(200); check("hidden = true", () => pm.expect(json.hidden).to.eql(true)); check("mọi báo cáo của P1 RESOLVED", () => { pm.expect(json.reports).to.have.length(2); json.reports.forEach((x) => pm.expect(x.status).to.eql("RESOLVED")); });',
});
r('TC-MOD-028: Người dùng không còn xem được bài đã ẩn', 'GET', '/api/posts/{{P1}}', { auth: 'tokB', test: 'status(404);' });
r('TC-MOD-017: Báo cáo bài đã bị ẩn', 'POST', '/api/reports', {
  auth: 'tokD', body: '{"targetType":"POST","targetId":{{P1}},"reasonCode":"SPAM"}', test: 'status(404);',
});
r('TC-MOD-029: Ẩn không có lý do', 'POST', '/api/moderation/targets/POST_COMMENT/{{C1}}/hide', {
  auth: 'tokM1', body: {}, test: 'status(400); contains("Vui lòng nhập lý do ẩn nội dung.");',
});
r('TC-MOD-032: Ẩn bài đã bị ẩn', 'POST', '/api/moderation/targets/POST/{{P1}}/hide', {
  auth: 'tokM1', body: { reason: 'Lần 2' }, test: 'status(409); contains("Nội dung này đã bị ẩn từ trước.");',
});
r('TC-MOD-033: Lịch sử kiểm duyệt ghi hành động ẩn', 'GET', '/api/moderation/actions', {
  auth: 'tokM1', test: 'status(200); check("mục đầu HIDE, targetId = P1, reportCount = 2", () => { const a = json.items[0]; pm.expect(a.action).to.eql("HIDE"); pm.expect(a.targetId).to.eql(Number(E("P1"))); pm.expect(a.reportCount).to.eql(2); });',
});

sub('4. Khôi phục và bỏ qua');
r('TC-MOD-036: Khôi phục bài đã ẩn', 'POST', '/api/moderation/targets/POST/{{P1}}/restore', {
  auth: 'tokM1', body: {},
  test: `status(200); check('hidden = false', () => pm.expect(json.hidden).to.eql(false));
api('GET', '/api/posts/' + E('P1'), 'tokB', undefined, (res) => check('user_b GET bài → 200', () => pm.expect(res.code).to.eql(200)));`,
});
r('TC-MOD-037: Khôi phục bài không bị ẩn', 'POST', '/api/moderation/targets/POST/{{P1}}/restore', {
  auth: 'tokM1', body: {}, test: 'status(409); contains("Nội dung này không bị ẩn.");',
});
r('TC-MOD-038: Bỏ qua báo cáo bình luận', 'POST', '/api/moderation/targets/POST_COMMENT/{{C1}}/dismiss', {
  auth: 'tokM1', body: {},
  test: 'status(200); check("báo cáo của C1 REJECTED", () => json.reports.forEach((x) => pm.expect(x.status).to.eql("REJECTED"))); check("bình luận vẫn hiển thị", () => pm.expect(json.hidden).to.eql(false));',
});
r('TC-MOD-039: Bỏ qua khi không còn báo cáo chờ', 'POST', '/api/moderation/targets/POST_COMMENT/{{C1}}/dismiss', {
  auth: 'tokM1', body: {}, test: 'status(409); contains("Không còn báo cáo nào đang chờ xử lý");',
});

sub('5. Phân quyền kiểm duyệt');
r('[Chuẩn bị] user_b báo cáo P3 của mod_2', 'POST', '/api/reports', {
  auth: 'tokB', body: '{"targetType":"POST","targetId":{{P3}},"reasonCode":"SPAM"}', test: 'status(200);',
});
r('TC-MOD-040: Kiểm duyệt viên ẩn bài của kiểm duyệt viên khác', 'POST', '/api/moderation/targets/POST/{{P3}}/hide', {
  auth: 'tokM1', body: { reason: 'Spam' },
  test: `status(403); contains("Chỉ quản trị viên mới được kiểm duyệt nội dung của");
api('GET', '/api/posts/' + E('P3'), 'tokB', undefined, (res) => check('P3 vẫn hiển thị', () => pm.expect(res.code).to.eql(200)));`,
});
r('TC-MOD-041: Quản trị viên ẩn bài của kiểm duyệt viên', 'POST', '/api/moderation/targets/POST/{{P3}}/hide', {
  auth: 'tokAdmin', body: { reason: 'Spam' }, test: 'status(200); check("hidden = true", () => pm.expect(json.hidden).to.eql(true));',
});
r('TC-MOD-043: Mở chi tiết bài chưa bị báo cáo', 'GET', '/api/moderation/targets/POST/{{P2}}', {
  auth: 'tokM1', test: 'status(404); contains("Không tìm thấy nội dung.");',
});

// =====================================================================================
mod('NFR');
// =====================================================================================
sub('Bảo mật');
r('TC-NFR-004: Đổi id tài nguyên bằng token người khác (IDOR)', 'GET', '/api/trips/{{T}}', {
  auth: 'tokD',
  test: `status(403);
const T = E('T');
api('PUT', '/api/trips/' + T, 'tokD', { title: 'IDOR' }, (res) => check('PUT chuyến đi bị 403', () => pm.expect(res.code).to.eql(403)));
api('PATCH', '/api/trips/days/destinations/' + E('A'), 'tokD', { field: 'note', value: 'IDOR' }, (res) => check('PATCH điểm đến bị 403', () => pm.expect(res.code).to.eql(403)));
api('GET', '/api/trips/' + T + '/members', 'tokD', undefined, (res) => check('GET members bị 403', () => pm.expect(res.code).to.eql(403)));
api('GET', '/api/trips/' + T + '/invitations', 'tokD', undefined, (res) => check('GET invitations bị 403', () => pm.expect(res.code).to.eql(403)));
api('DELETE', '/api/trips/' + T, 'tokD', undefined, (res) => {
  check('DELETE chuyến đi bị từ chối (400)', () => pm.expect(res.code).to.be.oneOf([400, 403]));
  api('GET', '/api/trips/' + T, 'tokA', undefined, (r2) => check('dữ liệu không đổi', () => { pm.expect(r2.code).to.eql(200); pm.expect(r2.json().title).to.eql('Lịch trình T'); pm.expect(JSON.stringify(r2.json())).to.not.include('IDOR'); }));
});`,
});
r('TC-NFR-006: Tải lên tệp không phải ảnh làm ảnh đại diện', 'POST', '/api/users/avatar', {
  auth: 'tokA', form: [{ key: 'file', type: 'file', src: 'fixtures/not-image.jpg' }],
  test: `status(400);
api('GET', '/api/users/profile', 'tokA', undefined, (res) => check('ảnh đại diện không đổi', () => pm.expect(res.json().avatar == null || res.json().avatar === '').to.eql(true)));`,
});
r('TC-NFR-007: Lỗi không lộ chi tiết hệ thống', 'POST', '/api/trips', {
  auth: 'tokA', body: '{"title": "JSON sai cú pháp", ',
  test: `check('mã 4xx', () => pm.expect(pm.response.code).to.be.within(400, 499));
const leaks = ['Exception', 'at hcmute', 'SQL', 'java.', 'trips.', 'Hibernate'];
check('body không lộ chi tiết', () => leaks.forEach((l) => pm.expect(raw).to.not.include(l)));
api('GET', '/api/trips/abc', 'tokA', undefined, (res) => {
  check('GET /api/trips/abc → 4xx', () => pm.expect(res.code).to.be.within(400, 499));
  check('GET /api/trips/abc không lộ chi tiết', () => leaks.forEach((l) => pm.expect(res.text()).to.not.include(l)));
});`,
});
r('TC-NFR-008: Chặn đăng nhập sai liên tục', 'POST', '/api/auth/login', {
  pre: `const tries = []; for (let i = 0; i < 10; i++) tries.push(i);
const next = () => { if (!tries.length) return; tries.pop(); api('POST', '/api/auth/login', null, { email: 'rate.1@example.com', password: 'SaiMatKhau' + tries.length }, next); };
next();`,
  body: { email: 'rate.1@example.com', password: '{{password}}' },
  test: 'status(429); check("có header Retry-After", () => pm.expect(pm.response.headers.get("Retry-After")).to.match(/^\\d+$/));',
});

// -------------------------------------------------------------------------------------
fs.writeFileSync(path.join(__dirname, 'TravelPlatform.postman_collection.json'), JSON.stringify(root, null, 2));
fs.writeFileSync(path.join(__dirname, 'local.postman_environment.json'), JSON.stringify({
  name: 'TravelPlatform – kiểm thử cục bộ',
  values: [
    { key: 'baseUrl', value: 'http://localhost:8081', enabled: true },
    { key: 'mailUrl', value: 'http://localhost:1080', enabled: true },
    { key: 'password', value: 'Passw0rd!', enabled: true },
  ],
}, null, 2));
console.log(`Đã sinh collection: ${tcIds.size} test case API`);
fs.writeFileSync(path.join(__dirname, 'tc-ids.txt'), [...tcIds].sort().join('\n') + '\n');
