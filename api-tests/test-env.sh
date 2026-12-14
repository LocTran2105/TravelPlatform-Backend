# Hàm dùng chung cho run-api-tests.sh và run-e2e-tests.sh (source, không chạy trực tiếp).
# Khởi động hộp thư giả lập + backend kiểm thử trên CSDL riêng (*_test), KHÔNG đụng CSDL dev.
# Cần có: ROOT, API_DIR, PORT, REPORT_DIR, TEST_DB, FRONTEND_URL.

load_db_credentials() {
  # Đọc thông tin CSDL từ .env nếu chưa có trong môi trường (không in ra màn hình)
  if [[ -z "${DB_USERNAME:-}" && -f "$ROOT/.env" ]]; then
    export DB_USERNAME="$(grep -E '^DB_USERNAME=' "$ROOT/.env" | head -1 | cut -d= -f2- | tr -d '\r')"
    export DB_PASSWORD="$(grep -E '^DB_PASSWORD=' "$ROOT/.env" | head -1 | cut -d= -f2- | tr -d '\r')"
  fi
}

ensure_jar() {
  JAR="$(ls "$ROOT"/target/Backend-*.jar 2>/dev/null | grep -v original | head -1)"
  if [[ -z "${SKIP_BUILD:-}" || -z "$JAR" ]]; then
    (cd "$ROOT" && ./mvnw -q -DskipTests package) || { echo "Build thất bại"; exit 1; }
    JAR="$(ls "$ROOT"/target/Backend-*.jar | grep -v original | head -1)"
  fi
}

port_in_use() {
  (exec 3<>"/dev/tcp/localhost/$1") 2>/dev/null
}

require_free_ports() {
  # Cổng đang bị chiếm (vd. tiến trình của lần chạy trước) thì dừng sớm, tránh dùng nhầm hộp thư/backend cũ
  for p in "$@"; do
    if port_in_use "$p"; then
      echo "Cổng $p đang được dùng bởi tiến trình khác. Hãy dừng tiến trình đó rồi chạy lại."; exit 1
    fi
  done
}

start_mail_sink() {
  # Chạy node trực tiếp (không qua subshell) để cleanup dừng đúng tiến trình
  node "$API_DIR/mail-sink.js" > "$REPORT_DIR/mail-sink.log" 2>&1 &
  MAIL_PID=$!
}

# $1: file exec của JaCoCo (bỏ trống = không đo độ phủ). Agent chạy chế độ tcpserver vì trên Windows
# lệnh kill dừng JVM đột ngột, agent không kịp ghi file; dữ liệu được lấy bằng dump_coverage trước khi dừng.
JACOCO_PORT="${JACOCO_PORT:-6300}"
start_backend() {
  local agent=()
  local jacoco
  jacoco="$(ls ~/.m2/repository/org/jacoco/org.jacoco.agent/*/org.jacoco.agent-*-runtime.jar 2>/dev/null | tail -1)"
  COVERAGE_FILE="${1:-}"
  if [[ -n "$COVERAGE_FILE" && -n "$jacoco" ]]; then
    agent=("-javaagent:$jacoco=output=tcpserver,address=localhost,port=$JACOCO_PORT")
  else
    COVERAGE_FILE=""
  fi
  java "${agent[@]}" -jar "$JAR" \
    --server.port="$PORT" \
    --spring.datasource.url="jdbc:mysql://localhost:3306/${TEST_DB}?createDatabaseIfNotExist=true" \
    --spring.flyway.enabled=false \
    --spring.jpa.hibernate.ddl-auto=create \
    --spring.mail.host=localhost --spring.mail.port=2525 \
    --spring.mail.username=noreply@travelplatform.test --spring.mail.password=unused \
    --spring.mail.properties.mail.from=noreply@travelplatform.test \
    --spring.mail.properties.mail.smtp.auth=false \
    --spring.mail.properties.mail.smtp.starttls.enable=false \
    --spring.mail.properties.mail.smtp.starttls.required=false \
    --spring.mail.properties.mail.smtp.ssl.enable=false \
    --app.frontend-url="$FRONTEND_URL" \
    --app.auth.allow-demo-signup=true --app.auth.email-dns-check=false \
    --app.cors.allowed-origins="$FRONTEND_URL" \
    > "$REPORT_DIR/backend.log" 2>&1 &
  BACKEND_PID=$!

  echo "Đang chờ backend kiểm thử khởi động ở cổng $PORT..."
  for i in $(seq 1 120); do
    local code
    code="$(curl -s -o /dev/null -w '%{http_code}' "http://localhost:$PORT/api/users/profile" || true)"
    [[ "$code" == "401" || "$code" == "403" ]] && return 0
    if ! kill -0 "$BACKEND_PID" 2>/dev/null; then echo "Backend dừng bất thường, xem $REPORT_DIR/backend.log"; exit 1; fi
    sleep 1
  done
  echo "Backend không khởi động kịp"; exit 1
}

seed_fixtures() {
  (cd "$API_DIR" && API_TEST_DB="$TEST_DB" node seed.js) || exit 1
}

# Lấy dữ liệu độ phủ từ agent (tcpserver) của backend đang chạy, ghi vào COVERAGE_FILE
dump_coverage() {
  [[ -n "${COVERAGE_FILE:-}" ]] || return 0
  (cd "$ROOT" && ./mvnw -q -o org.jacoco:jacoco-maven-plugin:dump -Djacoco.address=localhost       -Djacoco.port="$JACOCO_PORT" -Djacoco.destFile="$COVERAGE_FILE" -Djacoco.append=false -Djacoco.reset=false)     && echo "Đã lưu dữ liệu độ phủ: $COVERAGE_FILE" || echo "Không lấy được dữ liệu độ phủ (bỏ qua)"
}
