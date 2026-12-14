#!/usr/bin/env bash
# TC-NFR-003: quét OWASP ZAP trên backend kiểm thử :8081 (CSDL travelplatform_zap_test, KHÔNG đụng CSDL dev).
# Tiêu chí: 0 cảnh báo mức High. Báo cáo: nfr/zap/reports/zap-report.html (+ .json, summary.md)
# Cần ZAP 2.15+: đặt ZAP_HOME, hoặc mặc định ~/.cache/travelplatform-tools/ZAP_2.17.1
set -uo pipefail
cd "$(dirname "$0")/../.."
ROOT="$(pwd)"
API_DIR="$ROOT/api-tests"
ZAP_DIR="$ROOT/nfr/zap"
REPORT_DIR="$ZAP_DIR/reports"
PORT="${ZAP_API_PORT:-8081}"
TEST_DB="${ZAP_TEST_DB:-travelplatform_zap_test}"
FRONTEND_URL="http://localhost:5173"
ZAP_HOME="${ZAP_HOME:-$HOME/.cache/travelplatform-tools/ZAP_2.17.1}"
ZAP_JAR="$(ls "$ZAP_HOME"/zap-*.jar 2>/dev/null | head -1)"
[[ -n "$ZAP_JAR" ]] || { echo "Không thấy ZAP ở $ZAP_HOME (đặt ZAP_HOME)"; exit 1; }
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
start_backend ""
seed_fixtures

BASE="http://localhost:$PORT"
# Dữ liệu cho các đường dẫn cần id: 1 chuyến đi (lấy id ngày đầu) và 1 bài viết công khai của user_b
read -r TOKEN TRIP DAY POST < <(node -e "
const B='$BASE';
const j=async(m,p,t,b,form)=>{const h={};if(t)h.Authorization='Bearer '+t;let body;
 if(form){body=new FormData();for(const[k,v]of Object.entries(form))body.append(k,v);}else if(b){h['Content-Type']='application/json';body=JSON.stringify(b);}
 const r=await fetch(B+p,{method:m,headers:h,body});if(!r.ok)throw new Error(p+' '+r.status);return r.json();};
(async()=>{const a=(await j('POST','/api/auth/login',null,{email:'user.a@example.com',password:'Passw0rd!'})).token;
const b=(await j('POST','/api/auth/login',null,{email:'user.b@example.com',password:'Passw0rd!'})).token;
const t=await j('POST','/api/trips',a,{title:'ZAP',destination:'Hue',startDate:'2027-12-01',endDate:'2027-12-02'});
const d=await j('GET','/api/trips/'+t.id,a);
const p=await j('POST','/api/posts',b,null,{caption:'Bai viet cho ZAP',visibility:'PUBLIC'});
console.log(a,t.id,d.tripDays[0].id,p.id);})().catch(e=>{console.error(e.message);process.exit(1);});
") || exit 1
[[ -n "$POST" ]] || { echo "Không chuẩn bị được dữ liệu cho ZAP"; exit 1; }

sed -e "s#__BASE__#$BASE#g" -e "s#__TOKEN__#$TOKEN#g" -e "s#__TRIP__#$TRIP#g" -e "s#__DAY__#$DAY#g" \
    -e "s#__POST__#$POST#g" -e "s#__REPORT_DIR__#$(cygpath -m "$REPORT_DIR" 2>/dev/null || echo "$REPORT_DIR")#g" \
    "$ZAP_DIR/zap-plan.template.yaml" > "$REPORT_DIR/zap-plan.yaml"

ZAP_HOME_DIR="$REPORT_DIR/zap-home"
java -Xmx1g -jar "$ZAP_JAR" -cmd -dir "$ZAP_HOME_DIR" -port 8095 \
  -autorun "$(cygpath -m "$REPORT_DIR/zap-plan.yaml" 2>/dev/null || echo "$REPORT_DIR/zap-plan.yaml")" \
  > "$REPORT_DIR/zap.log" 2>&1
ZAP_EXIT=$?
rm -rf "$ZAP_HOME_DIR"
# Plan chứa JWT tạm thời của môi trường kiểm thử: không giữ lại trong báo cáo
sed -i "s#$TOKEN#<jwt-da-an>#g" "$REPORT_DIR/zap-plan.yaml" "$REPORT_DIR/zap.log" 2>/dev/null

python - "$REPORT_DIR/zap-report.json" <<'PY' | tee "$REPORT_DIR/summary.md"
import json, sys
sys.stdout.reconfigure(encoding="utf-8")
data = json.load(open(sys.argv[1], encoding="utf-8"))
names = {"3": "High", "2": "Medium", "1": "Low", "0": "Informational", "-1": "False Positive"}
counts = {v: 0 for v in names.values()}
rows = []
for site in data.get("site", []):
    for a in site.get("alerts", []):
        risk = names.get(str(a.get("riskcode")), "?")
        # alertFilter đánh dấu False Positive thì ZAP bỏ vị trí khỏi báo cáo nhưng vẫn giữ mục cảnh báo
        # rỗng (confidence 0, count 0): mục đó tính là False Positive, không phải High.
        if str(a.get("confidence")) == "0" or int(a.get("count", len(a.get("instances", [])))) == 0:
            risk = "False Positive"
        counts[risk] = counts.get(risk, 0) + 1
        rows.append((-1 if risk == "False Positive" else int(a.get("riskcode", 0)), risk, a.get("name"), a.get("count", len(a.get("instances", [])))))
print("### TC-NFR-003 – OWASP ZAP (tiêu chí: 0 cảnh báo High)\n")
print("| Mức | Số loại cảnh báo |\n|---|---:|")
for k in ["High", "Medium", "Low", "Informational", "False Positive"]:
    print(f"| {k} | {counts.get(k, 0)} |")
print("\n| Mức | Cảnh báo | Số vị trí |\n|---|---|---:|")
for _, risk, name, cnt in sorted(rows, reverse=True):
    print(f"| {risk} | {name} | {cnt} |")
print(f"\nKết luận TC-NFR-003: {'ĐẠT' if counts.get('High', 0) == 0 else 'KHÔNG ĐẠT'}")
PY
echo "ZAP thoát với mã $ZAP_EXIT. Báo cáo: nfr/zap/reports/"
