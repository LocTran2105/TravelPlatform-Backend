#!/usr/bin/env bash
# Chạy bộ kiểm thử API (Newman) trên backend + CSDL kiểm thử riêng, KHÔNG đụng CSDL dev.
#   1. Hộp thư giả lập (SMTP :2525, HTTP :1080)
#   2. Backend :8081 trên CSDL travelplatform_api_test (Hibernate tạo lại bảng mỗi lần chạy), gắn JaCoCo agent
#   3. Tạo tài khoản cố định (seed.js) -> sinh collection -> newman
# Cách dùng (từ thư mục gốc backend):  bash api-tests/run-api-tests.sh
# Biến môi trường: DB_USERNAME, DB_PASSWORD (mặc định đọc từ .env), API_TEST_DB, SKIP_BUILD=1
set -uo pipefail
cd "$(dirname "$0")/.."
ROOT="$(pwd)"
API_DIR="$ROOT/api-tests"
REPORT_DIR="$API_DIR/reports"
PORT="${API_TEST_PORT:-8081}"
TEST_DB="${API_TEST_DB:-travelplatform_api_test}"
FRONTEND_URL="http://localhost:5173"
source "$API_DIR/test-env.sh"

cleanup() {
  [[ -n "${BACKEND_PID:-}" ]] && kill "$BACKEND_PID" 2>/dev/null
  [[ -n "${MAIL_PID:-}" ]] && kill "$MAIL_PID" 2>/dev/null
  wait 2>/dev/null
}
trap cleanup EXIT

mkdir -p "$REPORT_DIR"
load_db_credentials
ensure_jar
require_free_ports 2525 1080 "$PORT"
start_mail_sink
start_backend "$ROOT/target/jacoco-api.exec"
seed_fixtures
(cd "$API_DIR" && node build-collection.js) || exit 1

(cd "$API_DIR" && npx newman run TravelPlatform.postman_collection.json \
  -e local.postman_environment.json --env-var "baseUrl=http://localhost:$PORT" \
  --working-dir "$API_DIR" --timeout-request 30000 \
  --reporters cli,junit,json \
  --reporter-junit-export reports/newman-junit.xml \
  --reporter-json-export reports/newman-report.json)
RESULT=$?
dump_coverage

echo "Kết quả newman: $RESULT (0 = tất cả pass). Báo cáo: api-tests/reports/"
exit $RESULT
