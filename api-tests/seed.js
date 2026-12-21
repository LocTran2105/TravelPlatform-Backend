// Tạo tài khoản cố định cho bộ kiểm thử API trong CSDL kiểm thử riêng (KHÔNG chạy trên CSDL dev).
// Chạy sau khi backend kiểm thử đã khởi động (Hibernate đã tạo bảng). Mọi tài khoản dùng mật khẩu Passw0rd!.
const mysql = require('mysql2/promise');
const bcrypt = require('bcryptjs');

const DB = process.env.API_TEST_DB || 'travelplatform_api_test';
if (!/_test$/.test(DB)) {
  console.error(`[seed] Từ chối chạy trên CSDL "${DB}": tên CSDL kiểm thử phải kết thúc bằng _test`);
  process.exit(1);
}

const PASSWORD = 'Passw0rd!';
const USERS = [
  // username (≤10), email, họ tên, role, status, lý do khóa
  ['user_a', 'user.a@example.com', 'Người dùng A', 'ROLE_TRAVELLER', 'ACTIVE', null],
  ['user_b', 'user.b@example.com', 'Người dùng B', 'ROLE_TRAVELLER', 'ACTIVE', null],
  ['user_c', 'user.c@example.com', 'Người dùng C', 'ROLE_TRAVELLER', 'ACTIVE', null],
  ['user_d', 'user.d@example.com', 'Người dùng D', 'ROLE_TRAVELLER', 'ACTIVE', null],
  ['user_e', 'user.e@example.com', 'Người dùng E', 'ROLE_TRAVELLER', 'ACTIVE', null],
  ['mod_1', 'mod.1@example.com', 'Kiểm duyệt viên 1', 'ROLE_MODERATOR', 'ACTIVE', null],
  ['mod_2', 'mod.2@example.com', 'Kiểm duyệt viên 2', 'ROLE_MODERATOR', 'ACTIVE', null],
  ['admin_1', 'admin.1@example.com', 'Quản trị viên 1', 'ROLE_ADMIN', 'ACTIVE', null],
  ['locked_1', 'locked.1@example.com', 'Tài khoản bị khóa', 'ROLE_TRAVELLER', 'LOCKED', 'Vi phạm quy định cộng đồng'],
  ['rate_1', 'rate.1@example.com', 'Kiểm thử giới hạn', 'ROLE_TRAVELLER', 'ACTIVE', null],
  ['partner_1', 'partner.1@example.com', 'Đối tác Một', 'ROLE_TRAVELLER', 'ACTIVE', null],
  ['cand_1', 'cand.1@example.com', 'Ứng viên kiểm duyệt', 'ROLE_TRAVELLER', 'ACTIVE', null],
  // Mô-đun USER: trang cá nhân, tìm kiếm, theo dõi, thông báo
  ['nu_lan', 'nu.lan@example.com', 'Trịnh Ngọc Lan', 'ROLE_TRAVELLER', 'ACTIVE', null],
  ['nu_mai', 'nu.mai@example.com', 'Trịnh Ngọc Mai', 'ROLE_TRAVELLER', 'ACTIVE', null],
  ['nu_hoa', 'nu.hoa@example.com', 'Hoa Trịnh Ngọc', 'ROLE_TRAVELLER', 'ACTIVE', null],
  ['nu_khoa', 'nu.khoa@example.com', 'Trịnh Ngọc Khóa', 'ROLE_TRAVELLER', 'LOCKED', 'Vi phạm quy định cộng đồng'],
];

async function main() {
  const conn = await mysql.createConnection({
    host: process.env.DB_HOST || 'localhost',
    port: Number(process.env.DB_PORT || 3306),
    user: process.env.DB_USERNAME,
    password: process.env.DB_PASSWORD,
    database: DB,
  });
  // Hibernate (ddl-auto=create) không tạo DEFAULT CURRENT_TIMESTAMP như lược đồ thật (database/*.sql, Flyway),
  // trong khi các entity để created_at/updated_at insertable=false → ngày tạo bị NULL. Bổ sung DEFAULT cho giống CSDL thật.
  const [cols] = await conn.query(
    `SELECT TABLE_NAME AS t, COLUMN_NAME AS c, COLUMN_TYPE AS type FROM information_schema.COLUMNS
     WHERE TABLE_SCHEMA = ? AND COLUMN_NAME IN ('created_at', 'updated_at') AND COLUMN_DEFAULT IS NULL
       AND DATA_TYPE IN ('datetime', 'timestamp')`, [DB]);
  for (const { t, c, type } of cols) {
    const precision = (/\((\d)\)/.exec(type) || [])[1];
    const now = precision ? `CURRENT_TIMESTAMP(${precision})` : 'CURRENT_TIMESTAMP';
    const onUpdate = c === 'updated_at' ? ` ON UPDATE ${now}` : '';
    await conn.query(`ALTER TABLE \`${t}\` MODIFY \`${c}\` ${type} NULL DEFAULT ${now}${onUpdate}`);
  }
  console.log(`[seed] bổ sung DEFAULT CURRENT_TIMESTAMP cho ${cols.length} cột created_at/updated_at`);

  const hash = await bcrypt.hash(PASSWORD, 10);
  for (const [username, email, fullName, role, status, reason] of USERS) {
    await conn.execute(
      `INSERT INTO users (username, email, full_name, password_hash, role, status, locked_reason, email_verified, created_at, updated_at)
       VALUES (?, ?, ?, ?, ?, ?, ?, 1, NOW(), NOW())
       ON DUPLICATE KEY UPDATE password_hash = VALUES(password_hash), role = VALUES(role), status = VALUES(status),
         locked_reason = VALUES(locked_reason), email_verified = 1, password_changed_at = NULL`,
      [username, email, fullName, hash, role, status, reason]);
  }
  // Thư viện ảnh bìa (UC_18): 1 ảnh đang dùng khớp điểm đến Nha Trang, 1 ảnh đã ngừng dùng
  await conn.query('DELETE FROM cover_images');
  await conn.query(
    `INSERT INTO cover_images (title, image_url, keywords, sort_order, active) VALUES
     ('Biển Nha Trang', 'https://example.com/covers/nha-trang.jpg', 'nha trang,khanh hoa', 1, 1),
     ('Ảnh đã ngừng dùng', 'https://example.com/covers/ngung-dung.jpg', 'nha trang', 2, 0)`);
  const [[retired]] = await conn.query("SELECT id FROM cover_images WHERE active = 0");
  console.log(`[seed] thư viện ảnh bìa: 1 ảnh đang dùng, 1 ảnh ngừng dùng (id ${retired.id})`);
  await conn.end();
  console.log(`[seed] ${USERS.length} tài khoản cố định đã sẵn sàng trong ${DB}`);
}

main().catch((e) => { console.error('[seed] lỗi:', e.message); process.exit(1); });
