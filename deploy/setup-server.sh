#!/usr/bin/env bash
# Cai dat may chu EC2 moi (Ubuntu 22.04/24.04) cho TravelPlatform. Chay lai bao nhieu lan cung an toan.
#
#   curl -fsSLO https://raw.githubusercontent.com/LocTran2105/TravelPlatform-Backend/main/deploy/setup-server.sh
#   bash setup-server.sh travelplatform.id.vn   # lan 1: swap + Docker + clone + tao .env (sinh san mat khau)
#   nano ~/TravelPlatform-Backend/deploy/.env    # dien Gmail, Cloudinary, Gemini, Google client id
#   bash setup-server.sh                         # lan 2: kiem tra .env, DNS, du lieu, tai image, chay, cai sao luu
#
# Bien tuy chon:
#   INIT_DATA=schema  CSDL trong (chua co file .sql trong deploy/initdb): nap san cau truc rong, khong hoi
#   BUILD=1           build image tai may thay vi tai image CI da build (cham, ton RAM)
#   SKIP_DNS_CHECK=1  bo qua kiem tra ten mien tro ve dung IP may nay
set -euo pipefail

REPO_OWNER=LocTran2105
BASE_DIR=${BASE_DIR:-$HOME}
BACKEND_DIR=$BASE_DIR/TravelPlatform-Backend
FRONTEND_DIR=$BASE_DIR/TravelPlatform-Frontend
DEPLOY_DIR=$BACKEND_DIR/deploy
ENV_FILE=$DEPLOY_DIR/.env

step() { printf '\n\033[1;34m==> %s\033[0m\n' "$*"; }
ok()   { printf '    \033[32mOK\033[0m %s\n' "$*"; }
warn() { printf '    \033[33mCANH BAO\033[0m %s\n' "$*"; }
die()  { printf '\n\033[31mLOI:\033[0m %s\n' "$*" >&2; exit 1; }

[ "$(id -u)" -ne 0 ] || die "Chay bang user thuong (vd. ubuntu), khong dung sudo/root."
command -v apt-get >/dev/null || die "Script danh cho Ubuntu/Debian."

# ---------------------------------------------------------------- 1. Swap
step "1/8 Swap"
if [ -n "$(swapon --show --noheadings)" ]; then
  ok "da co swap ($(free -h | awk '/^Swap:/{print $2}'))"
else
  sudo fallocate -l 2G /swapfile
  sudo chmod 600 /swapfile
  sudo mkswap /swapfile >/dev/null
  sudo swapon /swapfile
  grep -q '^/swapfile ' /etc/fstab || echo '/swapfile none swap sw 0 0' | sudo tee -a /etc/fstab >/dev/null
  echo 'vm.swappiness=10' | sudo tee /etc/sysctl.d/99-swap.conf >/dev/null
  sudo sysctl -q --system
  ok "tao swap 2 GB"
fi

# ---------------------------------------------------------------- 2. Docker
step "2/8 Docker"
if ! command -v docker >/dev/null; then
  curl -fsSL https://get.docker.com | sudo sh
  ok "cai Docker $(docker --version | awk '{print $3}' | tr -d ,)"
else
  ok "da co Docker $(docker --version | awk '{print $3}' | tr -d ,)"
fi
id -nG | grep -qw docker || sudo usermod -aG docker "$USER"
sudo systemctl enable --now docker >/dev/null 2>&1 || true
# Nhom docker chi co hieu luc tu lan dang nhap sau: trong lan chay nay dung sudo
if docker info >/dev/null 2>&1; then DOCKER=(docker); else DOCKER=(sudo docker); fi
compose() { (cd "$DEPLOY_DIR" && "${DOCKER[@]}" compose "$@"); }

# ---------------------------------------------------------------- 3. Ma nguon
step "3/8 Ma nguon"
command -v git >/dev/null || sudo apt-get install -y -qq git
for dir in "$BACKEND_DIR" "$FRONTEND_DIR"; do
  name=$(basename "$dir")
  if [ -d "$dir/.git" ]; then
    git -C "$dir" pull -q --ff-only origin main && ok "$name: da cap nhat ($(git -C "$dir" rev-parse --short HEAD))"
  else
    git clone -q "https://github.com/$REPO_OWNER/$name.git" "$dir" && ok "$name: da clone"
  fi
done

# ---------------------------------------------------------------- 4. .env
step "4/8 Cau hinh deploy/.env"
env_get() { grep -E "^$1=" "$ENV_FILE" | tail -n1 | cut -d= -f2- | sed -E 's/^"(.*)"$/\1/' || true; }
env_set() { # chi dien vao dong dang trong / dang bi comment, khong ghi de gia tri da co
  if grep -qE "^$1=.+" "$ENV_FILE"; then return; fi
  if grep -qE "^#? ?$1=" "$ENV_FILE"; then sed -i -E "s|^#? ?$1=.*|$1=$2|" "$ENV_FILE"; else echo "$1=$2" >> "$ENV_FILE"; fi
}
if [ ! -f "$ENV_FILE" ]; then
  domain=${1:-}
  [ -n "$domain" ] || read -rp "    Ten mien (de trong = chua co, chay HTTP bang IP): " domain
  cp "$DEPLOY_DIR/.env.example" "$ENV_FILE"
  chmod 600 "$ENV_FILE"
  sed -i -E "s|^DOMAIN=.*|DOMAIN=${domain:-:80}|" "$ENV_FILE"
  env_set MYSQL_ROOT_PASSWORD "$(openssl rand -hex 24)"
  env_set DB_PASSWORD "$(openssl rand -hex 24)"
  env_set JWT_SECRET "$(openssl rand -base64 48 | tr -d '\n')"
  env_set BACKEND_IMAGE "ghcr.io/${REPO_OWNER,,}/travelplatform-backend:latest"
  env_set WEB_IMAGE "ghcr.io/${REPO_OWNER,,}/travelplatform-web:latest"
  ok "tao $ENV_FILE (mat khau MySQL va JWT_SECRET da sinh ngau nhien)"
  echo
  echo "    Dien tiep cac khoa dich vu roi chay lai script:"
  echo "      nano $ENV_FILE"
  echo "      bash $0"
  exit 0
fi
chmod 600 "$ENV_FILE"
missing=()
for k in DOMAIN MYSQL_ROOT_PASSWORD DB_PASSWORD JWT_SECRET; do [ -n "$(env_get $k)" ] || missing+=("$k"); done
[ ${#missing[@]} -eq 0 ] || die "Thieu trong .env: ${missing[*]}"
ok "du bien bat buoc"
for k in GOOGLE_CLIENT_ID MAIL_USERNAME MAIL_PASSWORD CLOUDINARY_CLOUD_NAME CLOUDINARY_API_KEY CLOUDINARY_API_SECRET GEMINI_API_KEY_PRIMARY; do
  [ -n "$(env_get $k)" ] || warn "$k dang trong: tinh nang lien quan se khong chay"
done
DOMAIN=$(env_get DOMAIN)
if [ -n "${BUILD:-}" ]; then
  sed -i -E 's/^(BACKEND_IMAGE|WEB_IMAGE)=/# \1=/' "$ENV_FILE"
  ok "BUILD=1: build image tai may"
fi

# ---------------------------------------------------------------- 5. DNS
step "5/8 Ten mien"
PUBLIC_IP=$(curl -fsS --max-time 5 https://checkip.amazonaws.com || true)
if [ "$DOMAIN" = ":80" ]; then
  warn "chua co ten mien: chi HTTP tai http://$PUBLIC_IP (khong dang nhap Google, khong lay vi tri duoc)"
elif [ -n "${SKIP_DNS_CHECK:-}" ]; then
  warn "bo qua kiem tra DNS"
else
  resolved=$(getent ahostsv4 "$DOMAIN" | awk 'NR==1{print $1}' || true)
  if [ "$resolved" = "$PUBLIC_IP" ]; then
    ok "$DOMAIN -> $PUBLIC_IP"
  else
    die "$DOMAIN dang tro ve '${resolved:-khong co}', IP may nay la $PUBLIC_IP.
    Tao ban ghi A: @ -> $PUBLIC_IP o nha dang ky ten mien, doi vai phut roi chay lai.
    (Caddy chi xin duoc chung chi HTTPS khi ten mien tro dung may. Bo qua: SKIP_DNS_CHECK=1)"
  fi
fi

# ---------------------------------------------------------------- 6. Du lieu lan dau
step "6/8 Du lieu MySQL"
if "${DOCKER[@]}" volume inspect travelplatform_db-data >/dev/null 2>&1; then
  ok "da co volume du lieu: bo qua deploy/initdb"
elif compgen -G "$DEPLOY_DIR/initdb/*.sql" >/dev/null || compgen -G "$DEPLOY_DIR/initdb/*.sql.gz" >/dev/null; then
  ok "se nap lan dau: $(cd "$DEPLOY_DIR/initdb" && ls *.sql* | tr '\n' ' ')"
else
  # Flyway chi chay migration V2+ tren nen cau truc san co, nen CSDL khong duoc trong
  echo "    deploy/initdb chua co file .sql. Hai cach (xem deploy/initdb/README.md):"
  echo "      a) Mang du lieu tu may dev: mysqldump -> scp 01-data.sql vao $DEPLOY_DIR/initdb/ roi chay lai"
  echo "      b) Cai moi: cau truc rong tu database/travel_platform_db_merged.sql"
  choice=${INIT_DATA:-}
  [ -n "$choice" ] || read -rp "    Dung cach b ngay bay gio? [y/N] " choice
  case "$choice" in
    y|Y|schema) cp "$BACKEND_DIR/database/travel_platform_db_merged.sql" "$DEPLOY_DIR/initdb/00-schema.sql"
                ok "chep cau truc rong vao initdb/00-schema.sql" ;;
    *) die "Chua co du lieu khoi tao. Chep file .sql vao $DEPLOY_DIR/initdb/ roi chay lai." ;;
  esac
fi

# ---------------------------------------------------------------- 7. Chay
step "7/8 Khoi dong"
if grep -qE '^BACKEND_IMAGE=.+' "$ENV_FILE"; then
  compose pull -q
  compose up -d --no-build --remove-orphans
else
  compose up -d --build --remove-orphans
fi
backend=$(compose ps -q backend)
state=starting
for _ in $(seq 1 60); do   # toi da 5 phut (nap dump lon lan dau co the lau hon: chay lai script de doi tiep)
  state=$("${DOCKER[@]}" inspect -f '{{.State.Health.Status}}' "$backend" 2>/dev/null || echo starting)
  [ "$state" = healthy ] && break
  [ "$state" = unhealthy ] && break
  sleep 5
done
if [ "$state" != healthy ]; then
  compose ps
  compose logs --tail=60 backend
  die "backend chua healthy (trang thai: $state). Xem log o tren; sua .env roi chay lai script."
fi
ok "mysql + backend + web dang chay"
"${DOCKER[@]}" image prune -f >/dev/null

# ---------------------------------------------------------------- 8. Sao luu
step "8/8 Sao luu CSDL hang ngay (03:30)"
chmod +x "$DEPLOY_DIR/backup-db.sh"
cron_line="30 3 * * * $DEPLOY_DIR/backup-db.sh >> $HOME/backup.log 2>&1"
if crontab -l 2>/dev/null | grep -qF "$DEPLOY_DIR/backup-db.sh"; then
  ok "da co lich sao luu"
else
  (crontab -l 2>/dev/null || true; echo "$cron_line") | crontab -
  ok "them lich sao luu vao crontab"
fi

# ---------------------------------------------------------------- Xong
if [ "$DOMAIN" = ":80" ]; then url="http://$PUBLIC_IP"; else url="https://$DOMAIN"; fi
cat <<EOF

$(printf '\033[1;32m')Xong.$(printf '\033[0m') Mo $url (lan dau Caddy mat vai giay xin chung chi HTTPS).
Kiem tra: curl -fsS $url/health      -> {"status":"UP"}

Bat CI/CD tu deploy (lam o ca hai repo, xem deploy/README.md muc 9):
  1. Tao khoa cho GitHub Actions ngay tren may nay, copy khoa rieng duoc in ra:
       ssh-keygen -q -t ed25519 -N '' -C github-actions-deploy -f ~/deploy_key && cat ~/deploy_key.pub >> ~/.ssh/authorized_keys && cat ~/deploy_key && rm ~/deploy_key ~/deploy_key.pub
  2. GitHub repo -> Settings -> Secrets and variables -> Actions:
  Secret   DEPLOY_SSH_KEY = khoa rieng vua in (ca dong BEGIN/END)
  Variable DEPLOY_HOST    = ${PUBLIC_IP:-<Elastic IP>}
  Variable DEPLOY_USER    = $USER
  Variable PUBLIC_URL     = $url
EOF
