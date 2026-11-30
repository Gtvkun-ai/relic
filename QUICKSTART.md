# RELIC — Hướng Dẫn Khởi Động Nhanh (Quickstart)

> **RELIC** là nền tảng e-commerce bản giới hạn (Collectible Editions) được xây dựng theo kiến trúc Modular Monolith (Spring Boot Java 21 + React Vite TypeScript + PostgreSQL + Redis + RabbitMQ + Kafka + Mailpit).

---

## 1. Yêu cầu môi trường

- **Docker Desktop** (hoặc Docker Engine + Compose)
- **Java 21+** (JDK 21 hoặc mới hơn)
- **Node.js 20+** & **npm**

---

## 2. Bước 1: Khởi động Hạ tầng Docker

Từ thư mục gốc dự án:

### Cách A: Chạy toàn bộ ứng dụng bằng Docker (Infra + Backend + Frontend)

```powershell
cd infra
if (-not (Test-Path .env)) { Copy-Item .env.example .env }
docker compose --profile app --profile mail up -d --build
```

Sau khi container `healthy`:
- Frontend UI: [http://localhost:5173](http://localhost:5173)
- Backend API: [http://localhost:8080/api/v1/health](http://localhost:8080/api/v1/health)
- RabbitMQ UI: [http://localhost:15672](http://localhost:15672)
- Mailpit UI: [http://localhost:8025](http://localhost:8025)

### Cách B: Chạy riêng Infrastructure, Backend và Frontend trên host

```powershell
cd infra
if (-not (Test-Path .env)) { Copy-Item .env.example .env }
docker compose --profile mail up -d --wait
```

Compose tự đọc `infra/.env` để cấu hình các container. Lệnh này chỉ bật PostgreSQL, Redis, RabbitMQ, Kafka và Mailpit; backend và frontend không chạy trong Docker.

Kiểm tra trạng thái hạ tầng:

```powershell
docker compose --profile mail ps
```

| Dịch vụ | Cổng | Giao diện Web / URL |
|---|---|---|
| **PostgreSQL 17** | `5432` | `jdbc:postgresql://localhost:5432/relic` |
| **Redis 8** | `6379` | Cache UI Catalog |
| **RabbitMQ 4** | `5672`, `15672` | Management: [http://localhost:15672](http://localhost:15672) (User/Pass: `relic` / `relic_dev_password`) |
| **Kafka** | `9092` | Broker local cho analytics; chỉ bind vào loopback |
| **Mailpit** | `1025`, `8025` | Webmail xem email gửi đi: [http://localhost:8025](http://localhost:8025) |

---

## 3. Bước 2: Khởi động Backend riêng (Spring Boot)

Mở **Terminal 2** tại thư mục gốc repository, rồi chạy:

```powershell
Set-Location .\backend

# Đọc infra/.env vào process PowerShell hiện tại; không in các giá trị ra terminal.
Get-Content ..\infra\.env | ForEach-Object {
    if ($_ -match '^\s*(?<name>[A-Za-z_][A-Za-z0-9_]*)\s*=\s*(?<value>.*)\s*$') {
        $name = $Matches['name']
        $value = $Matches['value'].Trim()
        if ($value.Length -ge 2) {
            $first = $value[0]; $last = $value[$value.Length - 1]
            if (($first -eq '"' -and $last -eq '"') -or ($first -eq "'" -and $last -eq "'")) {
                $value = $value.Substring(1, $value.Length - 2)
            }
        }
        Set-Item -Path "Env:$name" -Value $value
    }
}

# Ánh xạ cổng/tên đăng nhập của các container sang địa chỉ localhost cho backend chạy trên host.
$env:SPRING_PROFILES_ACTIVE = 'local'
$env:SPRING_DATASOURCE_URL = "jdbc:postgresql://localhost:$($env:POSTGRES_PORT)/$($env:POSTGRES_DB)"
$env:SPRING_DATASOURCE_USERNAME = $env:POSTGRES_USER
$env:SPRING_DATASOURCE_PASSWORD = $env:POSTGRES_PASSWORD
$env:REDIS_HOST = 'localhost'
$env:RABBITMQ_HOST = 'localhost'
$env:KAFKA_BOOTSTRAP_SERVERS = "localhost:$($env:KAFKA_PORT)"
$env:SMTP_HOST = 'localhost'
$env:SMTP_PORT = $env:MAILPIT_SMTP_PORT

.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=local"
```

Đoạn PowerShell chỉ nạp biến vào **process hiện tại**; không sửa file và không in giá trị. Các dòng ánh xạ bên trên dùng port/password của cùng `infra/.env`, để backend host kết nối đúng PostgreSQL, Redis, RabbitMQ, Kafka và Mailpit.

Khi backend khởi động lần đầu, Flyway áp dụng các migration có trong `backend/src/main/resources/db/migration`. Nếu đặt `RELIC_BOOTSTRAP_ADMIN_EMAIL` và `RELIC_BOOTSTRAP_ADMIN_PASSWORD` trong `infra/.env`, profile `local` sẽ tạo tài khoản Admin demo.

Kiểm tra trạng thái backend: [http://localhost:8080/api/v1/health](http://localhost:8080/api/v1/health) → `{"status":"UP"}`

---

## 4. Bước 3: Khởi động Frontend riêng (React + Vite)

Mở **Terminal 3** tại thư mục gốc repository, rồi chạy:

```powershell
Set-Location .\frontend
$env:VITE_API_BASE_URL = 'http://localhost:8080'
npm ci
npm run dev
```

Mở [http://localhost:5173](http://localhost:5173). Frontend chỉ gọi REST API qua `VITE_API_BASE_URL`; trình duyệt không kết nối PostgreSQL. Chỉ đặt cấu hình public có tiền tố `VITE_` ở frontend. Không đặt DB password, JWT secret, VNPay hash secret, SMTP password hoặc API key trong biến `VITE_*` hay source frontend.

> **Port:** không chạy đồng thời frontend/backend trong Docker bằng profile `app` và các process Vite/Spring trên host vì chúng cùng dùng cổng `5173`/`8080`. Nếu profile `app` đang chạy, từ `infra/` dùng `docker compose --profile app stop frontend backend` để nhường hai cổng, các container hạ tầng vẫn tiếp tục chạy.

---

## 5. Hướng dẫn Tunnel VNPay Sandbox (Thanh toán thực nghiệm)

Để nhận webhook IPN từ VNPay về máy local trong quá trình demo:

1. Chạy tunnel qua ngrok hoặc Cloudflare:
   ```powershell
   ngrok http 8080
   ```
2. Lấy URL tunnel (ví dụ: `https://abcd-1234.ngrok-free.app`) và cấu hình:
   - IPN URL: `https://abcd-1234.ngrok-free.app/api/v1/payments/vnpay/ipn`
   - Return URL: `https://abcd-1234.ngrok-free.app/api/v1/payments/vnpay/return`
3. Cập nhật biến môi trường:
   ```powershell
   $env:VNPAY_TMN_CODE="<Mã Merchant VNPay Sandbox của bạn>"
   $env:VNPAY_HASH_SECRET="<Chuỗi bí mật VNPay Sandbox của bạn>"
   ```

---

## 6. Chạy Kiểm Thử Tự Động Toàn Diện

### Toàn bộ Backend Test Suite:
```powershell
cd backend
.\mvnw.cmd test "-Dspring.profiles.active=test" "-Duser.timezone=UTC"
```
*(Bao gồm: ModularArchitectureTest, Postgres Integration Tests, Cache Redis, VNPay HMAC-SHA512, Domain Events & Idempotent Notifications, Drops & Certificates)*

### Frontend Typecheck & Build:
```powershell
cd frontend
npx tsc -b
npm run build
```


## 7. V15 — Spring Kafka

`docker compose --profile app --profile mail up -d --build` (trong `infra/`) bổ sung Kafka KRaft, tổng cộng 7 container khi bật cả hai profile. Không xóa volume PostgreSQL. Flyway chạy migration V14 cho phiên bản ứng dụng V15.

- Trang chủ: Bán chạy / Thịnh hành 7 ngày.
- Tài khoản Merchant/Admin → Analytics: `#/admin/analytics` (hoặc `http://localhost:5173/#/admin/analytics`).
- Kafka dùng cho analytics; cấu hình local nằm trong `infra/docker-compose.yml`, consumer có thể tắt bằng biến môi trường khi cần demo mất broker.


## V16 — Microservices

Overlay microservice nằm trong `infra/docker-compose.microservices.yml`. Đây là chế độ mở rộng riêng; cần đọc `docs/architecture.md` và xem kỹ script `infra/v16_cutover.py` trước khi chuyển một database đang có dữ liệu.

## V17 — Collector Assistant (tùy chọn)
Trong chế độ distributed, thêm profile `ai` khi đã có OpenAI API key và service token riêng. Mặc định AI tắt, chức năng lọc Catalog vẫn hoạt động. Cấu hình mẫu nằm trong `infra/.env.example`.

## V18 — Monitoring (tùy chọn)

Monitoring được cấu hình trong `infra/docker-compose.observability.yml`; bật overlay này cùng compose chính và không xóa volume PostgreSQL.
