#!/usr/bin/env bash
# Chạy kiểm thử E2E (Selenium + Firefox, @Tag("e2e")) trên môi trường kiểm thử riêng, KHÔNG đụng CSDL dev:
#   hộp thư giả lập :2525/:1080, backend :8081 trên CSDL travelplatform_e2e_test (tạo lại bảng mỗi lần chạy),
#   tài khoản cố định (seed.js), frontend Vite :5174 trỏ tới backend :8081.
# Cách dùng (từ thư mục gốc backend):  bash api-tests/run-e2e-tests.sh
# Biến môi trường: FRONTEND_DIR (mặc định ../TravelPlatform-Frontend), E2E_HEADLESS (mặc định true), SKIP_BUILD=1,
#                  E2E_TESTS (mẫu -Dtest, mặc định tất cả test có tag e2e)
set -uo pipefail
cd "$(dirname "$0")/.."
ROOT="$(pwd)"
API_DIR="$ROOT/api-tests"
REPORT_DIR="$ROOT/target/e2e-env"
PORT="${E2E_API_PORT:-8081}"
WEB_PORT="${E2E_WEB_PORT:-5174}"
TEST_DB="${E2E_TEST_DB:-travelplatform_e2e_test}"
FRONTEND_URL="http://localhost:$WEB_PORT"
FRONTEND_DIR="${FRONTEND_DIR:-$ROOT/../TravelPlatform-Frontend}"
source "$API_DIR/test-env.sh"

cleanup() {
  [[ -n "${WEB_PID:-}" ]] && kill "$WEB_PID" 2>/dev/null
  [[ -n "${BACKEND_PID:-}" ]] && kill "$BACKEND_PID" 2>/dev/null
  [[ -n "${MAIL_PID:-}" ]] && kill "$MAIL_PID" 2>/dev/null
  wait 2>/dev/null
}
trap cleanup EXIT

[[ -d "$FRONTEND_DIR" ]] || { echo "Không thấy frontend ở $FRONTEND_DIR (đặt FRONTEND_DIR)"; exit 1; }
mkdir -p "$REPORT_DIR"
load_db_credentials
ensure_jar
require_free_ports 2525 1080 "$PORT" "$WEB_PORT"
start_mail_sink
start_backend "$ROOT/target/jacoco-e2e.exec"
seed_fixtures

# Frontend chạy bằng node trực tiếp (không qua npx/subshell) để cleanup dừng đúng tiến trình
VITE_API_BASE_URL="http://localhost:$PORT" node "$FRONTEND_DIR/node_modules/vite/bin/vite.js" "$FRONTEND_DIR" \
  --port "$WEB_PORT" --strictPort > "$REPORT_DIR/frontend.log" 2>&1 &
WEB_PID=$!
echo "Đang chờ frontend ở cổng $WEB_PORT..."
for i in $(seq 1 60); do
  [[ "$(curl -s -o /dev/null -w '%{http_code}' "$FRONTEND_URL/" || true)" == "200" ]] && break
  if ! kill -0 "$WEB_PID" 2>/dev/null; then echo "Frontend dừng bất thường, xem $REPORT_DIR/frontend.log"; exit 1; fi
  sleep 1
done

TEST_ARG=()
[[ -n "${E2E_TESTS:-}" ]] && TEST_ARG=("-Dtest=${E2E_TESTS}" "-Dsurefire.failIfNoSpecifiedTests=false")
./mvnw -B -o -Pe2e test -Djacoco.skip=true "${TEST_ARG[@]}" \
  -De2e.baseUrl="$FRONTEND_URL" -De2e.apiUrl="http://localhost:$PORT" -De2e.mailUrl="http://localhost:1080" \
  -De2e.headless="${E2E_HEADLESS:-true}" \
  -De2e.userA.email=user.a@example.com -De2e.userA.password='Passw0rd!'
RESULT=$?
dump_coverage
echo "Kết quả E2E: $RESULT (0 = tất cả pass). Báo cáo: target/surefire-reports, ảnh: target/e2e-screenshots"
exit $RESULT
