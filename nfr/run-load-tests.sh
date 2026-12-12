#!/usr/bin/env bash
# TC-NFR-001 / TC-NFR-002: kiểm thử hiệu năng và tải bằng JMeter trên môi trường kiểm thử riêng (KHÔNG đụng CSDL dev).
#   backend :8081 trên CSDL travelplatform_perf_test + tài khoản cố định + 5.000 địa điểm + 20 chuyến đi mẫu
#   nhóm "Hiệu năng" (10 × 30 vòng) rồi nhóm "Tải" (50 luồng, ramp-up 30 s, 300 s); báo cáo HTML trong nfr/reports/
# Cần JMeter 5.6+: đặt JMETER_HOME, hoặc để mặc định ~/.cache/travelplatform-tools/apache-jmeter-5.6.3
# Biến môi trường: LOAD_DURATION (giây, mặc định 300), SKIP_BUILD=1
set -uo pipefail
cd "$(dirname "$0")/.."
ROOT="$(pwd)"
API_DIR="$ROOT/api-tests"
NFR_DIR="$ROOT/nfr"
REPORT_DIR="$NFR_DIR/reports"
PORT="${PERF_API_PORT:-8081}"
TEST_DB="${PERF_TEST_DB:-travelplatform_perf_test}"
FRONTEND_URL="http://localhost:5173"
JMETER_HOME="${JMETER_HOME:-$HOME/.cache/travelplatform-tools/apache-jmeter-5.6.3}"
JMETER_JAR="$JMETER_HOME/bin/ApacheJMeter.jar"
[[ -f "$JMETER_JAR" ]] || { echo "Không thấy JMeter ở $JMETER_HOME (đặt JMETER_HOME)"; exit 1; }
source "$API_DIR/test-env.sh"

cleanup() {
  [[ -n "${BACKEND_PID:-}" ]] && kill "$BACKEND_PID" 2>/dev/null
  [[ -n "${MAIL_PID:-}" ]] && kill "$MAIL_PID" 2>/dev/null
  wait 2>/dev/null
}
trap cleanup EXIT

rm -rf "$REPORT_DIR"; mkdir -p "$REPORT_DIR"
load_db_credentials
ensure_jar
require_free_ports 2525 1080 "$PORT"
start_mail_sink
start_backend ""   # không gắn JaCoCo để số đo hiệu năng không bị ảnh hưởng
seed_fixtures
API_TEST_DB="$TEST_DB" node "$NFR_DIR/seed-perf.js" || exit 1
node "$NFR_DIR/prepare-trips.js" "http://localhost:$PORT" || exit 1

run_jmeter() { # $1 tên, các tham số còn lại truyền cho JMeter
  local name="$1"; shift
  # Gọi thẳng ApacheJMeter.jar: chạy được như nhau trên Windows (Git Bash), Linux, macOS
  java -Xms512m -Xmx1g -jar "$JMETER_JAR" -n -t "$NFR_DIR/jmeter/travelplatform-load.jmx" -Jport="$PORT" "$@" \
    -l "$REPORT_DIR/$name.jtl" -e -o "$REPORT_DIR/$name-report" -j "$REPORT_DIR/$name-jmeter.log"
}

echo "== TC-NFR-001: Hiệu năng (10 người dùng × 30 vòng) =="
run_jmeter perf -Jload_users=0 || exit 1
echo "== TC-NFR-002: Tải (50 luồng, ramp-up 30 s, ${LOAD_DURATION:-300} s) =="
run_jmeter load -Jperf_users=0 -Jload_duration="${LOAD_DURATION:-300}" || exit 1

python "$NFR_DIR/summarize-jtl.py" "$REPORT_DIR/perf.jtl" "$REPORT_DIR/load.jtl" | tee "$REPORT_DIR/summary.md"
