# RELIC — Hướng Dẫn Khởi Động Nhanh (Quickstart)

> **RELIC** là nền tảng e-commerce bản giới hạn (Collectible Editions) được xây dựng theo kiến trúc Modular Monolith (Spring Boot Java 21 + React Vite TypeScript + PostgreSQL + Redis + RabbitMQ + Mailpit).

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
cp .env.example .env
docker compose --profile app --profile mail up -d --build
```

Sau khi container `healthy`:
- Frontend UI: [http://localhost:5173](http://localhost:5173)
- Backend API: [http://localhost:8080/api/v1/health](http://localhost:8080/api/v1/health)
- RabbitMQ UI: [http://localhost:15672](http://localhost:15672)
- Mailpit UI: [http://localhost:8025](http://localhost:8025)

### Cách B: Chỉ chạy Hạ tầng Docker (Backend/Frontend chạy local để debug)

```powershell
cd infra
cp .env.example .env
docker compose --profile mail up -d
```

Xác nhận 4 container đang chạy ở trạng thái `healthy`:

```powershell
docker ps --format "table {{.Names}}\t{{.Status}}\t{{.Ports}}"
```

| Dịch vụ | Cổng | Giao diện Web / URL |
|---|---|---|
| **PostgreSQL 17** | `5432` | `jdbc:postgresql://localhost:5432/relic` |
| **Redis 8** | `6379` | Cache UI Catalog |
| **RabbitMQ 4** | `5672`, `15672` | Management: [http://localhost:15672](http://localhost:15672) (User/Pass: `relic` / `relic_dev_password`) |
| **Mailpit** | `1025`, `8025` | Webmail xem email gửi đi: [http://localhost:8025](http://localhost:8025) |

---

## 3. Bước 2: Khởi động Backend (Spring Boot)

```powershell
cd backend
$env:RELIC_BOOTSTRAP_ADMIN_EMAIL="admin@relic.local"
$env:RELIC_BOOTSTRAP_ADMIN_PASSWORD="admin-secret-2026"
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=local"
```

Khi backend khởi động lần đầu:
- Flyway tự động migrate toàn bộ schema từ V1 đến V12 (`drops`, `certificates`, `notification_outbox`).
- Seed sẵn 4 sản phẩm lưu niệm giới hạn và 2 đợt mở bán (Drop).
- Khởi tạo tài khoản quản trị `admin@relic.local`.

Kiểm tra trạng thái backend: [http://localhost:8080/api/v1/health](http://localhost:8080/api/v1/health) → `{"status":"UP"}`

---

## 4. Bước 3: Khởi động Frontend (React + Vite)

Trong một cửa sổ terminal mới:

```powershell
cd frontend
npm ci
npm run dev
```

Mở trình duyệt truy cập: [http://localhost:5173](http://localhost:5173)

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
