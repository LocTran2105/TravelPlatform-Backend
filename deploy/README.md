# Deploy TripMates lên một máy chủ (AWS EC2) bằng Docker

Toàn bộ hệ thống chạy trên **một máy chủ Ubuntu**, gồm 3 container:

```
Người dùng ──HTTPS──> web (Caddy: frontend + chứng chỉ HTTPS) ──/api/*──> backend (Spring Boot) ──> mysql
                       cổng 80/443 mở ra Internet                  chỉ trong mạng Docker        chỉ trong mạng Docker
```

| Tệp | Vai trò |
|---|---|
| `TravelPlatform-Backend/Dockerfile` | Build jar bằng Maven, chạy trên JRE 17 (giới hạn RAM sẵn) |
| `TravelPlatform-Frontend/Dockerfile` + `Caddyfile` | Build Vite, Caddy phục vụ file tĩnh, chuyển `/api` sang backend, tự xin HTTPS |
| `deploy/docker-compose.yml` | Ghép 3 container, volume dữ liệu, healthcheck, giới hạn RAM |
| `deploy/mysql/low-memory.cnf` | MySQL cho máy 1–2 GB RAM |
| `deploy/.env.example` | Mẫu biến môi trường của server |
| `deploy/initdb/` | Dữ liệu nạp vào MySQL lần đầu |
| `deploy/backup-db.sh` | Sao lưu CSDL hằng ngày |
| `deploy/setup-server.sh` | Cài máy chủ mới bằng một script (gộp mục 2–7) |

## Cách nhanh: `setup-server.sh`

Làm mục 1 (tạo EC2, Elastic IP) và trỏ tên miền về Elastic IP trước, rồi:

```bash
ssh -i travelplatform.pem ubuntu@<ELASTIC_IP>
curl -fsSLO https://raw.githubusercontent.com/LocTran2105/TravelPlatform-Backend/main/deploy/setup-server.sh
bash setup-server.sh <tên-miền>      # lần 1: swap, Docker, clone 2 repo, tạo deploy/.env (tự sinh mật khẩu MySQL, JWT_SECRET)
nano ~/TravelPlatform-Backend/deploy/.env   # điền Gmail, Cloudinary, Gemini, Google client id
bash setup-server.sh                 # lần 2: kiểm tra .env và DNS, nạp dữ liệu lần đầu, tải image, chạy, cài sao lưu
```

Chạy lại script bao nhiêu lần cũng được: bước nào đã xong thì bỏ qua. Mặc định server **tải image CI đã build sẵn** (GHCR, công khai), không build trên máy nên ~1 phút là chạy. Dữ liệu lần đầu: chép `01-data.sql` vào `deploy/initdb/` trước lần 2 (mục 4); không có thì script hỏi có dùng cấu trúc rỗng không (`INIT_DATA=schema` để khỏi hỏi). Cuối cùng script in sẵn lệnh tạo khóa SSH và giá trị cần điền vào GitHub để bật tự deploy (mục 9).

Các mục dưới đây là từng bước thủ công, để hiểu script làm gì hoặc sửa khi có lỗi.

## 1. Tạo máy EC2

1. Region **Asia Pacific (Singapore) `ap-southeast-1`**: gần Việt Nam nhất (độ trễ ~30–50 ms).
2. Launch instance:
   - AMI: **Ubuntu Server 24.04 LTS** (x86_64).
   - Instance type: **t3.small** (2 vCPU, 2 GiB). `t3.micro` chỉ có **1 GiB** (xem mục 8).
   - Key pair: tạo mới, tải file `.pem`, cất kỹ.
   - Storage: **20 GiB gp3**.
   - Security group: HTTP 80 và HTTPS 443 (Anywhere); SSH 22 (Anywhere nếu dùng CI/CD tự deploy: máy GitHub Actions không có IP cố định. Ubuntu trên EC2 chỉ cho đăng nhập bằng khóa nên vẫn an toàn; chưa dùng CI/CD thì để **My IP**).
3. Elastic IP: cấp một IP rồi gắn vào máy, để IP không đổi khi tắt/bật máy.
4. Billing → Budgets: tạo budget **10 USD/tháng** có gửi email cảnh báo, tránh tiêu hết credit mà không biết.

## 2. Cài đặt máy (chạy một lần)

```bash
ssh -i travelplatform.pem ubuntu@<ELASTIC_IP>

# Swap 2 GB: bắt buộc với máy 1–2 GB (Maven và npm khi build cần nhiều RAM)
sudo fallocate -l 2G /swapfile && sudo chmod 600 /swapfile && sudo mkswap /swapfile && sudo swapon /swapfile
echo '/swapfile none swap sw 0 0' | sudo tee -a /etc/fstab
echo 'vm.swappiness=10' | sudo tee /etc/sysctl.d/99-swap.conf && sudo sysctl --system

# Docker
curl -fsSL https://get.docker.com | sudo sh
sudo usermod -aG docker ubuntu && exit     # đăng nhập lại để có quyền docker
```

## 3. Lấy mã nguồn và điền cấu hình

```bash
ssh -i travelplatform.pem ubuntu@<ELASTIC_IP>
git clone https://github.com/LocTran2105/TravelPlatform-Backend.git
git clone https://github.com/LocTran2105/TravelPlatform-Frontend.git
cd TravelPlatform-Backend/deploy
cp .env.example .env && nano .env
```

Điền `deploy/.env`: `DOMAIN`, mật khẩu MySQL, `JWT_SECRET` (`openssl rand -base64 48`), Gmail, Cloudinary, Gemini, Google client id. Thiếu `JWT_SECRET` thì backend dừng khởi động (cố ý). Hai repo phải nằm cạnh nhau; nếu không, đặt `FRONTEND_DIR`.

## 4. Nạp dữ liệu lần đầu

Đọc `deploy/initdb/README.md`. Cách nên dùng: `mysqldump` CSDL trên máy dev rồi chép lên server, để giữ đủ tài khoản, chuyến đi và 50 đối tác demo:

```powershell
# trên máy Windows
scp -i travelplatform.pem 01-data.sql ubuntu@<ELASTIC_IP>:~/TravelPlatform-Backend/deploy/initdb/
```

## 5. Trỏ tên miền và chạy

1. Ở nhà đăng ký tên miền, tạo bản ghi **A**: `@` → `<ELASTIC_IP>`. Chờ `nslookup <tên-miền>` ra đúng IP.
2. Google Cloud Console → OAuth client → **Authorized JavaScript origins**: thêm `https://<tên-miền>`.
3. Chạy:

```bash
cd ~/TravelPlatform-Backend/deploy
docker compose up -d --build      # lần đầu ~10–15 phút trên t3.small (Maven + npm)
docker compose ps                 # đợi backend và mysql "healthy"
docker compose logs -f backend    # Ctrl+C để thoát
```

Mở `https://<tên-miền>`. Caddy tự xin chứng chỉ HTTPS trong lần truy cập đầu.

**Tên miền phụ (`www`, tên miền cũ):** liệt kê trong `REDIRECT_DOMAINS`, cách nhau dấu phẩy, ví dụ `REDIRECT_DOMAINS=www.<tên-miền>, <tên-miền-cũ>`. Mỗi tên được cấp HTTPS riêng và chuyển hướng vĩnh viễn (301) về `https://<tên-miền>`, giữ nguyên đường dẫn, nên link đã gửi trước đó vẫn mở được. Bản ghi A của các tên này cũng phải trỏ về Elastic IP. Sửa xong chạy `docker compose up -d web`.

**Chưa có tên miền:** đặt `DOMAIN=:80` rồi mở `http://<ELASTIC_IP>`. Chỉ dùng để thử: không có HTTPS thì trình duyệt không cho đăng nhập Google và không cho lấy vị trí (chế độ "Đang đi"). Có thể dùng tạm tên miền miễn phí kiểu DuckDNS để có HTTPS.

## 6. Cập nhật phiên bản mới

```bash
cd ~/TravelPlatform-Backend && git pull
cd ~/TravelPlatform-Frontend && git pull
cd ~/TravelPlatform-Backend/deploy && docker compose up -d --build
docker image prune -f             # xóa image cũ cho đỡ tốn ổ đĩa
```

Flyway tự chạy migration mới khi backend khởi động. Dữ liệu nằm trong volume `db-data` nên không mất khi build lại.

**Quay lại bản trước (rollback):** `git checkout <commit-cũ>` ở repo bị lỗi rồi `docker compose up -d --build`. Migration đã chạy thì không tự lùi: sao lưu trước khi cập nhật bản có migration.

## 7. Vận hành

| Việc | Lệnh |
|---|---|
| Trạng thái, RAM, CPU | `docker compose ps` · `docker stats --no-stream` · `free -h` |
| Log | `docker compose logs --tail=200 backend` (log tự xoay vòng, tối đa 100 MB) |
| Health (không mở ra Internet) | `docker compose exec backend wget -qO- localhost:8080/actuator/health` → `{"status":"UP"}` |
| Khởi động lại | `docker compose restart backend` (container treo sẽ được healthcheck đánh dấu unhealthy) |
| Sao lưu tự động | `chmod +x backup-db.sh` rồi thêm vào `crontab -e`: `30 3 * * * /home/ubuntu/TravelPlatform-Backend/deploy/backup-db.sh >> /home/ubuntu/backup.log 2>&1` |
| Khôi phục | `gunzip -c backups/<file>.sql.gz \| docker compose exec -T mysql sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD"'` |
| Tắt hẳn để tiết kiệm credit | Stop instance trên AWS (Elastic IP gắn với máy đang tắt vẫn bị tính phí nhỏ) |

## 8. Chọn cấu hình máy

Đo trên máy dev với đúng tham số RAM của Docker (13/12/2026): backend khởi động ~11 s, chiếm **~480 MB**; MySQL với `low-memory.cnf` ~300–400 MB; Caddy ~30 MB; Ubuntu + Docker ~250 MB. Tổng **~1,1–1,2 GB**.

- **t3.small (2 GiB): nên dùng.** Dư RAM, chạy mượt cho demo và vài chục người dùng cùng lúc.
- **t3.micro (1 GiB): chạy được nhưng dễ chậm.** Tổng RAM cần vượt 1 GiB nên máy phải dùng swap, lúc đông người hoặc khi build sẽ ì. Nếu vẫn dùng, giảm trong `.env`:

  ```
  JAVA_OPTS=-Xms128m -Xmx320m -XX:MaxMetaspaceSize=160m -XX:+UseSerialGC -Xss512k
  BACKEND_MEM_LIMIT=560m
  MYSQL_MEM_LIMIT=350m
  ```

  và hạ `innodb_buffer_pool_size` trong `mysql/low-memory.cnf` xuống `96M`.

Dòng t3 là loại "burstable": CPU chỉ chạy hết tốc độ khi còn tín dụng CPU. Web demo phần lớn thời gian rảnh nên tích đủ tín dụng; việc ngốn tín dụng nhất là **build image** trên máy.

## 9. CI/CD: push lên `main` là tự test, build và deploy

Mỗi repo có một workflow gồm 6 chặng (backend: `.github/workflows/ci.yml`, frontend: `.github/workflows/ci-cd.yml`). Backend: build → phân tích tĩnh (CodeQL) → test + độ phủ (JaCoCo) → quét bảo mật (gitleaks, OSV-Scanner) → Docker image (đẩy lên GitHub Container Registry) → deploy. Frontend: lint → build → CodeQL → quét bảo mật (npm audit, gitleaks) → Docker image → deploy.

- Pull Request: chạy 5 chặng đầu (image chỉ build, không đẩy), không deploy.
- Push vào `main`: chạy đủ 6 chặng. Chặng deploy chỉ chạy khi đã cài như dưới đây; chưa cài thì tự bỏ qua, pipeline vẫn xanh.
- Ngoài ra, `uptime.yml` (repo backend) kiểm tra web 30 phút một lần. Web sập thì lần chạy đó đỏ và GitHub gửi email báo.

### Cài một lần (làm ở **cả hai** repo, trừ bước 4)

1. **Khóa SSH riêng cho deploy** (trên máy Windows):

   ```powershell
   ssh-keygen -t ed25519 -f deploy_key -N '""' -C github-actions-deploy
   type deploy_key.pub | ssh -i travelplatform.pem ubuntu@<ELASTIC_IP> "cat >> ~/.ssh/authorized_keys"
   ```

2. GitHub repo → **Settings → Secrets and variables → Actions**:
   - Tab *Secrets*: `DEPLOY_SSH_KEY` = toàn bộ nội dung file `deploy_key` (khóa riêng, gồm cả dòng BEGIN/END).
   - Tab *Variables*: `DEPLOY_HOST` = Elastic IP, `DEPLOY_USER` = `ubuntu`, `PUBLIC_URL` = `https://<tên-miền>` (không có `/` cuối).
   - Frontend có thể thêm *Variable* `VITE_GOOGLE_CLIENT_ID` (bỏ trống thì dùng client id mặc định trong code).
3. Push một commit vào `main`, đợi pipeline xanh. Trên trang GitHub cá nhân, mục **Packages**, sẽ có `travelplatform-backend` và `travelplatform-web`. Vào từng package → *Package settings* → **Change visibility → Public**, để server tải được mà không cần đăng nhập. (Đã làm: ngày 14/12/2026 cả hai image tải ẩn danh được.)
4. Trong `deploy/.env` trên server, thêm (`setup-server.sh` tự thêm):

   ```
   BACKEND_IMAGE=ghcr.io/loctran2105/travelplatform-backend:latest
   WEB_IMAGE=ghcr.io/loctran2105/travelplatform-web:latest
   ```

   Từ đây server **không build nữa** mà tải image CI đã build sẵn. Máy nhỏ không tốn RAM/CPU để build, deploy chỉ mất khoảng 1 phút.

Xong thì xóa file `deploy_key` trên máy (khóa đã nằm trong GitHub Secrets).

### Quay lại bản trước

Mỗi image được gắn tag bằng mã commit. Vào tab **Actions**, mở lần chạy xanh của bản muốn quay về, bấm **Re-run jobs → 6. Deploy staging**. Server sẽ tải đúng image của commit đó.

