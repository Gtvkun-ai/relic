# RELIC — DEMO RUNBOOK (Sổ tay học để demo khi bảo vệ)

> Tài liệu điều tra **chỉ đọc**, đối chiếu từng thao tác demo với mã nguồn thật trên nhánh `master`.
> Quy tắc: **khi kịch bản thuyết trình và code mâu thuẫn, CODE thắng.** Mọi lệnh/đường dẫn giữ nguyên văn.
> Repo: `c:\Users\Gtvkun\Documents\GitHub\relic` (Windows / PowerShell).

---

## TÓM TẮT NHANH (đọc trước nếu gấp)

**Lệnh khởi động DUY NHẤT (chạy trong thư mục `infra/`):**
```powershell
docker compose -f docker-compose.yml -f docker-compose.microservices.yml -f docker-compose.observability.yml --profile app --profile mail --profile distributed --profile ai --profile observe up -d
```
Lệnh này đúng với code: 5 profile (`app`, `mail`, `distributed`, `ai`, `observe`) đều tồn tại trong 3 file compose (đã kiểm chứng).

**3 rủi ro live lớn nhất:**
1. **Act 1 `mode: AI` nhiều khả năng KHÔNG hiện.** Mặc định `RELIC_AI_ENABLED=false` (`infra/.env.example`). Nếu không cấu hình key Gemini thật, trợ lý luôn trả `mode: FILTER`. Màn "CHAOS KILL" vẫn chứng minh được fail-open, nhưng câu nói "trước là AI, sau là FILTER" sẽ sai nếu chưa bật AI.
2. **`infra/seed-demo-orders.ps1` sẽ LỖI trên DB mới.** Script dùng UUID sản phẩm cứng, nhưng catalog seed tạo sản phẩm với **UUID ngẫu nhiên** (chỉ `slug` cố định). UUID trong script không khớp DB fresh ⇒ API trả 404/400.
3. **Tên container trong lệnh `docker stop` chỉ đúng một nửa.** `relic-redis` đúng (có `container_name`). Nhưng `infra-analytics-service-1` / `infra-ai-service-1` chỉ đúng **khi tên project Compose là `infra`** (mặc định theo tên thư mục). Nếu chạy từ nơi khác hoặc đổi tên project thì tiền tố đổi ⇒ `docker stop` fail.

**Đường dẫn runbook:** `c:\Users\Gtvkun\Documents\GitHub\relic\.agents\tasks\DEMO_RUNBOOK.md`

---

## Phân vai: VPS (sân khấu chính) ⇔ Docker local (chaos)

> **Chủ trương demo:** phần mua bán/vận hành bình thường trình trên **VPS** — bản triển khai thật, chạy liên tục, ổn định. Phần **chịu lỗi** (tắt/scale container) và phần **quan sát** (Jaeger/Grafana) + **kiểm email Mailpit** chạy trên **Docker local** (stack đầy đủ ~15 container), vì không ai tắt nóng service trên bản production đang phục vụ và chỉ có **một** instance VPS.

**Câu mở màn phần VPS (nói khi bắt đầu):**
> “VPS là bản chạy thật trên Internet, chạy liên tục ổn định — em demo mua bán và quản trị trực tiếp trên đó.”

**Câu chuyển cảnh VPS → local (nói khi sắp vào phần chaos):**
> “Phần chịu lỗi cần tắt nóng từng service. Em không tắt trên bản VPS đang phục vụ, nên chuyển sang bản Docker 15 container ở máy để phá trực tiếp.”

**Bảng phân vai (căn theo cấu hình `infra/docker-compose.staging.yml`):**

| Hạng mục demo | Chạy ở đâu | Vì sao |
| :--- | :--- | :--- |
| Duyệt catalog / mua hàng (add-to-cart, checkout) | **VPS** (fallback: local 5173) | Luồng chính, không đụng tới việc tắt service; VPS là bản thật đang phục vụ |
| Đơn **PENDING_CONFIRMATION** + giữ chỗ 15 phút | **VPS** (fallback: local) | Thuộc luồng mua bán bình thường |
| Thanh toán: VietQR confirm (an toàn) / VNPay sandbox (nếu cấu hình) | **VPS** (fallback: VietQR local) | VNPay IPN cần public URL ⇒ chỉ VPS nhận được; VietQR confirm chạy ở cả hai (xem §3 Act 3) |
| Act 3 — forged return URL (Return ≠ Settle) | **VPS** qua domain (fallback: localhost) | Cần đi qua đường public của VPS; localhost là bản chắc chắn chạy |
| Admin `#/admin` (kho/đơn/users, CẤP MERCHANT) | **VPS** ưu tiên (chạy được cả hai) | Chỉ là UI + API, không tắt service |
| Act 1 — CHAOS KILL (`docker stop` Redis/Analytics/AI) | **LOCAL** | Tắt nóng service — không làm trên VPS đang phục vụ; VPS chỉ có 1 instance |
| Act 2 — SCALE worker (`--scale notification-service=3`) | **LOCAL** | Scale container — chỉ làm trên stack local |
| Act 2 — Testcontainers race test (`mvnw.cmd test …`) | **LOCAL** | Cần Docker + Testcontainers trên máy, không liên quan VPS |
| Act 4 — Jaeger / Grafana / Prometheus | **LOCAL** | Staging VPS **không** nạp `docker-compose.observability.yml` ⇒ gần như chắc chắn không mở ra ngoài (xem bên dưới) |
| Act 3/4 — kiểm email ở Mailpit `8025` | **LOCAL** | VPS ép `RELIC_MAIL_ENABLED=false` ở cả backend lẫn notification-service ⇒ không có email xác nhận ở Mailpit trên VPS |

**Sự thật cấu hình VPS (từ `infra/docker-compose.staging.yml` — xác thực bằng đọc file):**
- Chỉ **frontend** được publish, và chỉ ra **loopback**: `127.0.0.1:${FRONTEND_PORT:-5173}:80`. Mọi cổng khác (`postgres`, `redis`, `rabbitmq`, `kafka`, `mailpit`, `backend`) đều `!reset []` ⇒ **không** mở ra ngoài. Truy cập công khai đi qua **domain** nhờ **reverse proxy TLS do host quản lý**.
- Staging **không** gồm `docker-compose.observability.yml` ⇒ Jaeger/Grafana/Prometheus **gần như chắc chắn không** mở ra ngoài trên VPS.
- VPS ép `RELIC_MAIL_ENABLED=false` ở **cả** `backend` **và** `notification-service` ⇒ **không** có email xác nhận rơi vào Mailpit trên VPS.
- VPS chạy profiles `local,microservices` (full container), image theo **release digest**.

**Giả định cần TỰ XÁC NHẬN trước giờ demo (mặc định đã chốt, nhưng phải kiểm lại):**
- ⚠️ **Domain VPS** = `https://relic-85-211-248-166.sslip.io` (lấy từ kịch bản thuyết trình). *Cần tự xác nhận trước giờ demo* domain còn sống và đúng.
- ⚠️ **Đường `/api` return có public không:** backend cổng `8080` **không** public trên VPS; frontend reverse-proxy `/api` và `/swagger` (theo các commit trước). *Cần tự xác nhận trước giờ demo* rằng `…/api/v1/payments/vnpay/return` truy cập được qua domain. Nếu **không** chắc, dùng **cả hai** đường: thử trên domain VPS **và** giữ bản `localhost` làm fallback chắc chắn chạy.
- ⚠️ **VNPay env trên VPS:** VNPay sandbox IPN **có thể** gọi về VPS (public URL) ⇒ thanh toán VNPay sandbox thật khả thi trên VPS **nếu** đã cấu hình VNPay env; nếu chưa, VietQR “XÁC NHẬN ĐÃ THANH TOÁN” chạy ở cả hai. *Cần tự xác nhận trước giờ demo* VNPay env có được set trên VPS không. Mặc định an toàn: VietQR; VNPay-trên-VPS là điểm cộng “nếu đã cấu hình”.
- ⚠️ **Observability trên VPS:** *Cần tự xác nhận trước giờ demo* không có Jaeger/Grafana/Prometheus nào mở ra ngoài trên VPS (theo cấu hình staging thì không nạp observability).

---

## 0. Tóm tắt & điều kiện tiên quyết

### 0.1. Phải cài sẵn
| Thành phần | Phiên bản | Nguồn kiểm chứng |
| :--- | :--- | :--- |
| Docker Desktop (có Compose v2) | mới, hỗ trợ `docker compose` + `--profile` | `infra/docker-compose*.yml` dùng cú pháp profiles v2 |
| JDK | **Java 21** | `backend/pom.xml` → `<java.version>21</java.version>` |
| Node.js (chỉ khi chạy Vite dev tay) | Node 20+ (khuyến nghị cho Vite 8) | `frontend/package.json`: `vite ^8.3.0`, `@types/node ^24` |
| Maven | KHÔNG cần cài — dùng `backend/mvnw.cmd` | `backend/mvnw`, `backend/mvnw.cmd` tồn tại |

> **RAM:** stack đầy đủ bật cả 5 profile sẽ chạy ~13–15 container (3 Postgres, Redis, RabbitMQ, Kafka, backend, frontend, mailpit, notification-service, analytics-service, ai-service, prometheus, grafana, jaeger). Thực tế cần **~8 GB RAM trống trở lên**; Docker Desktop nên cấp ≥ 8 GB. Kafka đã bị giới hạn heap `-Xms256m -Xmx512m` (compose) nên đỡ hơn một chút.

### 0.2. Ghi chú rủi ro trung thực (1 đoạn)
Thứ dễ vỡ nhất khi demo là **AI `mode: AI`** (phụ thuộc key Gemini thật + mạng ra `generativelanguage.googleapis.com`) và **thanh toán VNPay** (IPN từ VNPay **không thể** gọi về `localhost` khi demo ở local). Phương án an toàn: (a) với trợ lý, nếu không chắc có key thì **demo thẳng `mode: FILTER`** và giải thích đó chính là bằng chứng "AI là phần hy sinh được"; (b) với thanh toán, dùng **nút VietQR "XÁC NHẬN ĐÃ THANH TOÁN"** (`POST /orders/{id}/confirm-vietqr`) để lên CONFIRMED tại chỗ, không phụ thuộc ngân hàng/VNPay.

> **Lưu ý phân vai (xem "Phân vai: VPS ⇔ Docker local" ở trên):** phần mua bán/quản trị demo trên **VPS** (bản thật, chạy liên tục); phần chaos (tắt/scale container), Jaeger/Grafana và kiểm Mailpit chạy trên **LOCAL**. Rủi ro VNPay nói trên là cho **đường local**; trên **VPS** (public URL) IPN gọi về được **nếu** VNPay env đã cấu hình (⚠️ cần tự xác nhận).

---

## 1. Chuẩn bị môi trường (làm ở nhà, 1 lần)

### 1.1. Tạo `infra/.env` từ mẫu
`infra/.env` đã tồn tại (KHÔNG in giá trị bí mật ra). Nếu phải tạo lại, copy từ `infra/.env.example`. Các **KEY** (chỉ tên, không phải giá trị) cần quan tâm cho demo:

**Bắt buộc để stack chạy / Grafana lên được:**
- `POSTGRES_DB`, `POSTGRES_USER`, `POSTGRES_PASSWORD`, `POSTGRES_PORT`
- `RABBITMQ_USER`, `RABBITMQ_PASSWORD`, `RABBITMQ_PORT`, `RABBITMQ_MANAGEMENT_PORT`
- `REDIS_PASSWORD`, `REDIS_PORT`
- `RELIC_NOTIFICATION_TOKEN`, `RELIC_ANALYTICS_TOKEN` — compose microservices dùng `:?` (thiếu là fail khởi động). *(nguồn: `docker-compose.microservices.yml`)*
- `RELIC_NOTIFICATION_DB_PASSWORD`, `RELIC_ANALYTICS_DB_PASSWORD` — cũng `:?`.
- `RELIC_GRAFANA_PASSWORD` — **`:?` bắt buộc**, thiếu là Grafana không khởi động. *(nguồn: `docker-compose.observability.yml`)*

**Để có admin + mail (Act 3, Act 4):**
- `RELIC_BOOTSTRAP_ADMIN_EMAIL`, `RELIC_BOOTSTRAP_ADMIN_PASSWORD` — mẫu đặt `admin@relic.local` / `admin-secret-2026`. *(nguồn: `.env.example` + `LocalAdminBootstrap.java`)*
- `RELIC_MAIL_ENABLED` — **đặt `true`** để email xác nhận chạy. ⚠️ Lưu ý: trong `docker-compose.microservices.yml`, **backend** bị ép `RELIC_MAIL_ENABLED: "false"` (Core không gửi mail ở profile microservices); mail do **notification-service** gửi, biến này mới điều khiển worker. *(nguồn: microservices.yml)*
- `SMTP_HOST` (mặc định `mailpit`), `SMTP_PORT` (`1025`), `MAILPIT_WEB_PORT` (`8025`).

**Để trợ lý trả `mode: AI` (Act 1 — tùy chọn):**
- `RELIC_AI_ENABLED` — **đặt `true`** (mặc định `false`). *(nguồn: `.env.example`, `application.yml` `relic.ai.enabled`)*
- `RELIC_AI_TOKEN` — **phải ≥ 32 byte**, nếu ngắn hơn backend sẽ **ném lỗi khi khởi động** (`CollectorAssistant.java`: "RELIC_AI_TOKEN phải có ít nhất 32 byte"). Token này phải giống nhau giữa backend và ai-service.
- `RELIC_AI_KEYS` — danh sách API key Gemini, phân tách dấu phẩy (xoay vòng). Trống thì fallback `OPENAI_API_KEY`. *(nguồn: `docker-compose.microservices.yml` ai-service, `services/ai/application.yml` `relic.ai.keys`)*
- `OPENAI_API_KEY` — key dự phòng nếu không dùng `RELIC_AI_KEYS`.
- `RELIC_AI_MODEL` — mẫu đặt `gemma-3-27b-it`; `RELIC_AI_BASE_URL` trỏ `.../v1beta/openai`.

**Thanh toán (Act 3):**
- VietQR dùng được ngay nhờ mặc định: `VIETQR_BANK_BIN=970422` (MB Bank), `VIETQR_ACCOUNT_NUMBER=0794447631`, `VIETQR_ACCOUNT_NAME="LAM HAN DAT"`. Backend coi là "configured" khi `bank-bin` khớp 6 chữ số và account number/name không rỗng (`VietQrPaymentController.config()`).
- VNPay sandbox (tùy chọn nâng cao): `VNPAY_TMN_CODE`, `VNPAY_HASH_SECRET`, `VNPAY_RECONCILE_ENABLED=true` để bật job QueryDR. Mặc định `false`.

> **Quyết định AI trước giờ demo:** nếu bạn KHÔNG có key Gemini hợp lệ, **giữ `RELIC_AI_ENABLED=false`** và luyện kịch bản Act 1 theo hướng "FILTER-only" (xem §3). Đừng bật AI với token rác — backend sẽ không khởi động được.

### 1.2. Seed dữ liệu
- **Catalog + tồn kho tự seed** khi chạy profile `local` (mặc định). Không cần làm gì thêm:
  - `LocalCatalogDemoData` (`@Profile("local")`, `ApplicationRunner`) seed **22 sản phẩm tham khảo** theo slug (Godzilla/Ultraman/Street Fighter/Adventure Time/Batman/Superman… mỗi sản phẩm `editionSize = 12`). 4 sản phẩm "core" cũ (`moon-phase-field-notes`, `obsidian-relay-model`, `signal-fragment-03`, `field-recorder-miniature`) bị **archive** trong cùng runner, nên không hiện trên storefront.
  - `LocalInventoryDemoData` (`@Profile("local")`, chạy khi `ApplicationReadyEvent`) khởi tạo tồn kho = `editionSize` cho các slug đó, **chỉ khi chưa có stock** (restart không tạo trùng).
  - ⇒ DB fresh **không rỗng**: có ~22 sản phẩm, mỗi cái 12 bản.
- **`infra/seed-demo-orders.ps1`: KHÔNG chạy như hiện trạng trên DB mới.** Script dùng UUID cứng (`0ce73ec0-...`) nhưng sản phẩm được tạo bằng `Product.active(...)` với UUID ngẫu nhiên ⇒ không khớp. (Xem Phụ lục "Discrepancies".) Nếu cần đơn hàng mẫu cho Act 4, dùng cách thủ công: đăng nhập customer → thêm vào giỏ → checkout → (tùy) confirm bằng admin.

### 1.3. Tạo / nâng quyền tài khoản
**Admin:** tự động tạo khi có `RELIC_BOOTSTRAP_ADMIN_EMAIL` + `RELIC_BOOTSTRAP_ADMIN_PASSWORD` (cả hai không rỗng), và chỉ khi email chưa tồn tại (`LocalAdminBootstrap.java`). Dùng `admin@relic.local` / `admin-secret-2026` (hoặc giá trị bạn đặt) để **đăng nhập admin** tại `/#/login`. Profile microservices vẫn chứa `local` (`SPRING_PROFILES_ACTIVE=local,microservices`) nên bootstrap vẫn chạy.

**Customer:** đăng ký trực tiếp ở `/#/register` (ví dụ `khach@relic.local` / `password-123`). Mọi tài khoản mới mặc định role `CUSTOMER` (`UserAccount.register`).

**Nâng MERCHANT (cho Act 4 / Slide 8):** đăng nhập admin, mở `/#/admin` → mục **Users** → bấm **CẤP MERCHANT**. Dưới nền nó gọi:
```
POST /api/v1/admin/identity/users/{userId}/merchant   (yêu cầu role ADMIN)
```
*(nguồn: `IdentityAdminController.grantMerchant`, `IdentityAdminService.grantMerchant` → `user.grantRole(MERCHANT)`)*. **KHOÁ** tài khoản = `POST /api/v1/admin/identity/users/{userId}/status` với `status=SUSPENDED` (hoặc `DISABLED`).

> **Chuẩn bị tối thiểu để vào bàn demo:** 1 tài khoản admin đã đăng nhập ở một tab, 1 tài khoản customer đã đăng nhập ở tab khác (hoặc cửa sổ ẩn danh).

---

## 2. Khởi động stack (trước giờ demo)

### 2.1. Lệnh khởi động (đã kiểm chứng)
Chạy **trong thư mục `infra/`** (để Compose lấy tên project = `infra`, khớp tên container `infra-...-1`):
```powershell
cd c:\Users\Gtvkun\Documents\GitHub\relic\infra
docker compose -f docker-compose.yml -f docker-compose.microservices.yml -f docker-compose.observability.yml --profile app --profile mail --profile distributed --profile ai --profile observe up -d
```
Lần đầu nên thêm `--build` (image backend/frontend/worker/ai build từ source):
```powershell
docker compose -f docker-compose.yml -f docker-compose.microservices.yml -f docker-compose.observability.yml --profile app --profile mail --profile distributed --profile ai --profile observe up -d --build
```

### 2.2. Chờ healthy & kiểm tra
- Backend health (đã kiểm chứng `HealthController`): 
  ```powershell
  curl http://localhost:8080/api/v1/health
  ```
  Kỳ vọng JSON: `{"status":"UP","service":"relic-backend"}`.
- Xem tất cả container Up:
  ```powershell
  docker ps
  ```
  Kỳ vọng ~13–15 dòng Up. Các tên có `container_name` cố định: `relic-postgres`, `relic-rabbitmq`, `relic-kafka`, `relic-redis`, `relic-mailpit`, `relic-backend`, `relic-frontend`. Các service microservices/observability KHÔNG có `container_name` ⇒ tên dạng `infra-notification-service-1`, `infra-analytics-service-1`, `infra-ai-service-1`, `infra-notification-db-1`, `infra-analytics-db-1`, `infra-prometheus-1`, `infra-grafana-1`, `infra-jaeger-1`.

### 2.3. URL mở sẵn trên trình duyệt
> **Bảng dưới là các URL của stack LOCAL.** Trên **VPS**, chỉ có site qua domain `https://relic-85-211-248-166.sslip.io` (⚠️ cần tự xác nhận); mọi cổng hạ tầng (8080/8025/16686/3000/9090/5432/15672…) **không** mở ra ngoài trên VPS (frontend chỉ bind loopback, reverse proxy TLS do host quản lý). Vì vậy Jaeger/Grafana/Mailpit chỉ xem được ở **local**.

| Dịch vụ | URL | Ghi chú kiểm chứng |
| :--- | :--- | :--- |
| **Frontend (full-stack compose)** | `http://localhost:5173` | compose `frontend` map `${FRONTEND_PORT:-5173}:80` (Nginx). **KHÔNG phải** Vite dev. |
| Vite dev (chỉ khi `npm run dev` thủ công) | `http://localhost:5173` | `package.json` script `dev=vite`; mặc định Vite cũng 5173 ⇒ đừng chạy song song với frontend container. |
| Backend API / Swagger | `http://localhost:8080` · `http://localhost:8080/swagger-ui.html` | `SWAGGER_ENABLED` mặc định `true`. |
| Mailpit (email) | `http://localhost:8025` | compose `MAILPIT_WEB_PORT:-8025`. |
| Jaeger (traces) | `http://localhost:16686` | observability, bind `127.0.0.1:16686`. |
| Grafana | `http://localhost:3000` | user `admin`, pass = `RELIC_GRAFANA_PASSWORD` (mẫu `change-me-local-v18`). Dashboard tiêu đề **"RELIC V18 – System Overview"**. |
| Prometheus | `http://localhost:9090` | bind `127.0.0.1:9090`. |
| RabbitMQ Management | `http://localhost:15672` | user/pass = `RABBITMQ_USER`/`RABBITMQ_PASSWORD`. |
| PostgreSQL | `localhost:5432` | chỉ cần khi thao tác DB. |

> **Trỏ chuột `mode:` ở đâu?** Có **hai** widget trợ lý, cả hai gọi `POST /api/v1/assistant/recommend`:
> 1. Mục trang chủ **"03 / PRIVATE CONCIERGE — Cố vấn sưu tầm riêng"** (`CollectorAssistantPanel.tsx`).
> 2. **Nút chat nổi "SupportWidget"** (`StorefrontEnhancements.tsx`).
> Dòng chữ hiện ra: `mode: AI` ⇒ "**Gợi ý theo sở thích bằng Spring AI.**"; `mode: FILTER` ⇒ "**Đang dùng bộ lọc … (AI chưa khả dụng)…**". Đây là chỗ chỉ tay để chứng minh fail-open.

---

## 3. Kịch bản 4 màn — lệnh & thao tác đã kiểm chứng

### ACT 1 — CHAOS KILL (fail-open)
**Nói:** "Em hỏi trợ lý sưu tầm, rồi giết Redis + Analytics + AI, cửa hàng vẫn chạy."
**Thao tác:**
1. Đăng nhập customer → mở Concierge (hoặc nút chat) → nhập sở thích (vd "godzilla kaiju figure") → **GỢI Ý SẢN PHẨM**.
   - Nếu đã bật AI đúng: dòng chữ "Gợi ý … bằng Spring AI" (`mode: AI`), ~1–2s.
   - Nếu **chưa** bật AI: sẽ là `mode: FILTER` ngay từ đầu (xem rủi ro §0.2).
2. Giết 3 dịch vụ phụ:
   ```powershell
   docker stop relic-redis infra-analytics-service-1 infra-ai-service-1
   ```
   > ⚠️ **Kiểm tra tên trước** bằng `docker ps`. Nếu tên project ≠ `infra`, đổi `infra-` thành tiền tố thật. `relic-redis` luôn đúng.
3. Tải lại trang catalog → **vẫn hiển thị** (Redis fail-open: cache miss → đọc PostgreSQL). *(cơ chế: `application.yml` cache Redis timeout ngắn 500ms/750ms + CacheErrorHandler fail-open; compose ghi chú Redis là cache thuần.)*
4. Hỏi trợ lý lần nữa → kỳ vọng **`mode: FILTER`**, không lỗi (AI chết → `CollectorAssistant.recommend` rơi về `filterByPreference`, trả `FILTER`).
5. Hồi phục:
   ```powershell
   docker start relic-redis infra-analytics-service-1 infra-ai-service-1
   ```
**Kỳ vọng:** cửa hàng không sập, trợ lý chuyển FILTER, 0 lỗi.
**Fallback nếu hỏng:** nếu `docker stop` báo "No such container", chạy `docker ps` lấy đúng tên rồi stop lại. Nếu AI vốn chưa bật, nói thẳng: "AI là phần hy sinh được, hệ thống đã ở chế độ FILTER và vẫn phục vụ mua hàng."

### ACT 2 — SCALE & RACE (chống oversell)
**Nói:** "Nhân bản worker thông báo lên 3, và chứng minh hai người tranh bản cuối — một thắng, một bị 409."
**Thao tác A (scale):**
```powershell
cd c:\Users\Gtvkun\Documents\GitHub\relic\infra
docker compose -f docker-compose.yml -f docker-compose.microservices.yml -f docker-compose.observability.yml --profile app --profile mail --profile distributed --profile ai --profile observe up -d --scale notification-service=3
```
Kỳ vọng `docker ps` thấy `infra-notification-service-1/2/3`. (Service tên `notification-service`, không có `container_name` ⇒ scale được; nếu có container_name thì scale sẽ lỗi — ở đây OK.)
**Thao tác B (race test — nên chạy TRƯỚC giờ demo và chụp màn hình BUILD SUCCESS):**
```powershell
cd c:\Users\Gtvkun\Documents\GitHub\relic\backend
.\mvnw.cmd test -Dtest=InventoryPostgresIntegrationTest -Dspring.profiles.active=test -Duser.timezone=UTC
```
- Test **có thật**: `backend/src/test/java/com/relic/inventory/InventoryPostgresIntegrationTest.java`, dùng `CyclicBarrier` ở `publicServiceNeverOversellsWhenTwoBuyersRaceForLastUnit()` (một thành công, một nhận `INSUFFICIENT_STOCK`/`CONCURRENT_UPDATE`).
- ⚠️ **Cần Docker đang chạy**: test dùng Testcontainers `postgres:17-alpine` (`PostgresTestcontainersConfiguration.java`). Không có Docker ⇒ test fail.
**Kỳ vọng:** `BUILD SUCCESS`, không oversell.
**Fallback:** nếu không kịp chạy live (Testcontainers kéo image lâu), dùng ảnh chụp log `BUILD SUCCESS` đã chạy ở nhà; giải thích bằng DB CHECK `reserved <= on_hand` + `@Version`.

### ACT 3 — ANTI-TAMPER (Return ≠ Settle)
**Nói:** "Checkout giữ hàng 15 phút; giả mạo URL return không chốt được đơn; chỉ thanh toán thật mới CONFIRMED."
**Thao tác:**
1. Customer: thêm sản phẩm vào giỏ → **Checkout** (`POST /api/v1/orders/checkout`) → đơn ở trạng thái **PENDING_CONFIRMATION**, giữ chỗ **15 phút** (`Order.create`: `reservationExpiresAt = now + Duration.ofMinutes(15)`).
2. Giả mạo URL return trên trình duyệt:
   - **Bản VPS (ưu tiên — qua domain):**
     ```
     https://relic-85-211-248-166.sslip.io/api/v1/payments/vnpay/return?vnp_ResponseCode=00&vnp_TxnRef=hack123
     ```
     > ⚠️ *Cần tự xác nhận trước giờ demo:* backend `8080` **không** public trên VPS; đường này chỉ chạy nếu frontend reverse-proxy `/api` ra ngoài (theo các commit trước). Nếu không chắc `…/api/v1/payments/vnpay/return` reachable qua domain → dùng bản localhost bên dưới làm fallback chắc chắn chạy.
   - **Bản localhost (fallback — bản chắc chắn chạy, giữ nguyên):**
     ```
     http://localhost:8080/api/v1/payments/vnpay/return?vnp_ResponseCode=00&vnp_TxnRef=hack123
     ```
   **Kỳ vọng (cả hai):** chỉ bị **redirect** về frontend với `vnpayReturn=invalid` (chữ ký sai); **đơn vẫn PENDING**. *(kiểm chứng `VnpayPaymentController.returned()`: comment "A signed browser return is informative only; never transitions stock/payment/order state" — không đổi stock/payment/order.)*
3. Thanh toán thật:
   - **Trên VPS (sân khấu chính):** mở trang thanh toán đơn → panel **VietQR** → bấm **"XÁC NHẬN ĐÃ THANH TOÁN"** (`POST /api/v1/orders/{orderId}/confirm-vietqr` ⇒ **CONFIRMED**, commit kho). VietQR là đường **an toàn, chạy ở cả hai**. **Điểm cộng (nếu đã cấu hình VNPay env trên VPS):** vì VPS có public URL nên VNPay sandbox IPN gọi về được ⇒ có thể demo thanh toán VNPay sandbox thật. ⚠️ *Cần tự xác nhận trước giờ demo* VNPay env đã set trên VPS; nếu chưa, chỉ dùng VietQR.
   - **Trên local (fallback):** giống hệt — panel **VietQR** → **"XÁC NHẬN ĐÃ THANH TOÁN"**. *(kiểm chứng `VietQrPaymentPanel.tsx` + `OrderingController.confirmVietQrPayment`.)*
4. Kiểm **email xác nhận** → làm trên **LOCAL**: mở **Mailpit** `http://localhost:8025` → thấy email (bất đồng bộ qua notification-service, cần `RELIC_MAIL_ENABLED=true` cho worker). ⚠️ **Không kiểm email trên VPS**: staging ép `RELIC_MAIL_ENABLED=false` ở cả backend lẫn notification-service ⇒ không có email rơi vào Mailpit trên VPS (và Mailpit cũng không mở ra ngoài).
**Kỳ vọng:** URL giả mạo bị từ chối, đơn vẫn PENDING; sau VietQR confirm → CONFIRMED; email xác nhận xem ở Mailpit **local**.
**Fallback thanh toán:**
- Trên **local**, VNPay IPN **không thể** về localhost (xem §6) ⇒ **đừng** demo "trả tiền VNPay thật" ở local. Dùng **VietQR confirm** là đường chuẩn. (Trên **VPS** thì IPN gọi về được nếu VNPay env đã cấu hình — xem bước 3.)
- Nếu muốn, có thể confirm bằng admin: `POST /api/v1/orders/{orderId}/confirm` (role MERCHANT/ADMIN) — cùng đường commit kho như VNPay IPN.

### ACT 4 — TRACE & ADMIN
**Nói:** "Trace phân tán ở Jaeger, dashboard ở Grafana, và khu admin quản trị kho/đơn/người dùng."

> **Phân vai:** Jaeger/Grafana (và bước kiểm email ở Mailpit) demo trên **LOCAL Docker**, vì staging VPS **không** nạp `docker-compose.observability.yml` nên **không** mở các cổng này ra ngoài (⚠️ *cần tự xác nhận trước giờ demo* không có observability nào exposed trên VPS). **Admin** `/#/admin` chạy được cả hai — **ưu tiên demo trên VPS**.

**Thao tác:**
1. **Jaeger (LOCAL)** `http://localhost:16686` → chọn service **`relic-backend`** (tên từ `spring.application.name`) → tìm trace của request vừa tạo. Trace bật nhờ observability (`RELIC_TRACE_EXPORT=true`, endpoint `http://jaeger:4318/v1/traces`).
2. **Grafana (LOCAL)** `http://localhost:3000` (admin / `RELIC_GRAFANA_PASSWORD`) → dashboard **"RELIC V18 – System Overview"**.
3. **Admin** `/#/admin` (đăng nhập admin — **ưu tiên trên VPS qua domain**, fallback localhost):
   - **Kho**: xem `on_hand` / `reserved` / `available`; **Nhập thêm** (restock) có `@Version` (optimistic lock).
   - **Đơn hàng**: timeline trạng thái + thông tin VNPay.
   - **Users**: **CẤP MERCHANT** / **KHOÁ** (SUSPENDED).
**Kỳ vọng:** thấy trace, dashboard có dữ liệu, thao tác admin chạy.
**Fallback:** nếu Grafana trống số liệu, nhắc "Prometheus retention 7 ngày, cần vài request để có điểm dữ liệu"; tạo vài request rồi refresh. Nếu Jaeger trống, gửi 1–2 request mới (sampling mặc định đã =1.0 ở observability).

---

## 4. Luyện tập (checklist tự chấm)

**Kiểm trước (làm ở nhà, phía VPS):**
- V1. [ ] ⚠️ **Mở thử domain VPS và đăng nhập admin từ ở nhà**: vào `https://relic-85-211-248-166.sslip.io` → site load → `/#/login` đăng nhập admin OK (*cần tự xác nhận domain đúng + còn sống*).
- V2. [ ] Trên VPS: luồng mua chạy — duyệt catalog → add-to-cart → checkout → đơn **PENDING**.
- V3. [ ] Trên VPS: admin `/#/admin` mở được (kho/đơn/users).
- V4. [ ] ⚠️ (nếu định demo) thử `…/api/v1/payments/vnpay/return?...` qua domain VPS xem có reachable không; nếu không → dùng bản localhost fallback.

**Thứ tự chạy thử (dry-run) + thời lượng gợi ý (~8–10 phút):**

*Phía LOCAL (chaos + observability + email):*
1. [ ] (ở nhà) `mvnw.cmd test -Dtest=InventoryPostgresIntegrationTest …` → **BUILD SUCCESS** (chụp màn hình). *(~2–4 phút lần đầu do kéo image)*
2. [ ] `docker compose … up -d` → `docker ps` tất cả Up (~13–15 container). *(~1–2 phút sau build)*
3. [ ] `curl http://localhost:8080/api/v1/health` → `UP`.
4. [ ] Mở sẵn tab LOCAL: storefront 5173, Swagger 8080, Mailpit 8025, Jaeger 16686, Grafana 3000, admin `/#/admin` — **cộng** tab VPS domain.
5. [ ] Trợ lý hiện `mode: AI` (nếu bật AI) HOẶC chủ động chấp nhận `mode: FILTER`.
6. [ ] `docker stop relic-redis infra-analytics-service-1 infra-ai-service-1` → reload storefront vẫn load. *(chỉ chạy ở LOCAL — không tắt trên VPS)*
7. [ ] Hỏi trợ lý lại → `mode: FILTER`, 0 lỗi → `docker start …` hồi phục.
8. [ ] Scale `--scale notification-service=3` → thấy `...-1/2/3`. *(chỉ ở LOCAL)*
9. [ ] Checkout → đơn PENDING; mở URL giả mạo `…vnp_TxnRef=hack123` → đơn **vẫn PENDING** (thử bản VPS domain; fallback localhost).
10. [ ] VietQR **XÁC NHẬN ĐÃ THANH TOÁN** → **CONFIRMED** → Mailpit (**LOCAL**) có **đúng 1** email xác nhận (không trùng dù 3 worker — consumer idempotent). ⚠️ Trên VPS không có email này (mail bị tắt).
11. [ ] Admin **CẤP MERCHANT** cho 1 user → user có thêm role MERCHANT (ưu tiên trên VPS).
12. [ ] Jaeger có trace `relic-backend`; Grafana mở được dashboard. *(chỉ ở LOCAL)*

---

## 5. Khôi phục & dọn dẹp

```powershell
# Bật lại container đã stop ở Act 1
docker start relic-redis infra-analytics-service-1 infra-ai-service-1

# Thu notification-service về 1
cd c:\Users\Gtvkun\Documents\GitHub\relic\infra
docker compose -f docker-compose.yml -f docker-compose.microservices.yml -f docker-compose.observability.yml --profile app --profile mail --profile distributed --profile ai --profile observe up -d --scale notification-service=1

# Dừng toàn bộ (giữ dữ liệu volume)
docker compose -f docker-compose.yml -f docker-compose.microservices.yml -f docker-compose.observability.yml --profile app --profile mail --profile distributed --profile ai --profile observe down

# Teardown sạch cả volume (XOÁ dữ liệu DB/cache/uploads — dùng khi muốn reset seed)
docker compose -f docker-compose.yml -f docker-compose.microservices.yml -f docker-compose.observability.yml --profile app --profile mail --profile distributed --profile ai --profile observe down -v
```
> Phải truyền ĐỦ cả 3 `-f` và 5 `--profile` khi `down` để Compose nhận diện hết service của các profile (nếu không, một số container của profile sẽ không bị gỡ).

---

## 6. Câu hỏi phản biện khi đứng máy

- **"Vì sao không demo VNPay thật ở local?"** Vì VNPay gửi IPN (`GET /api/v1/payments/vnpay/ipn`) từ server VNPay về **public URL**; `localhost` không thể nhận. Local chốt đơn bằng **VietQR confirm** hoặc admin confirm — cùng một đường commit kho với IPN (`OrderingService.confirm`). Nếu muốn đối soát thật: bật `VNPAY_RECONCILE_ENABLED=true` để `VnpayReconciliationJob` tự gọi **QueryDR** lên sandbox (chủ động kéo, không chờ IPN).
- **"URL return giả mạo chứng minh gì?"** Rằng hệ thống theo nguyên tắc **Return ≠ Settle**: `vnpay/return` chỉ để hiển thị cho trình duyệt, **không bao giờ** đổi trạng thái đơn/kho/thanh toán (code controller ghi rõ). Chốt đơn chỉ qua IPN/QueryDR có chữ ký hợp lệ.
- **"`mode: FILTER` chứng minh gì?"** Rằng AI là **phần hy sinh được**: khi ai-service chết/quá tải, Core tự lọc sản phẩm từ PostgreSQL và vẫn trả gợi ý — luồng mua không bị kéo sập (circuit breaker `RemoteCallGuard` trong `CollectorAssistant`).
- **"Giết Redis sao shop không sập?"** Redis chỉ là cache tăng tốc read; cache miss → đọc PostgreSQL (source of truth), timeout cache 500–750ms + fail-open. Compose cố ý không mount volume cho Redis.

---

## Phụ lục A — Bảng service / cổng / profile (từ compose)

| Service (khoá compose) | container_name thực tế | Cổng host | Profile | File compose |
| :--- | :--- | :--- | :--- | :--- |
| postgres | `relic-postgres` | `${POSTGRES_PORT}:5432` (5432) | (mặc định, luôn chạy) | docker-compose.yml |
| rabbitmq | `relic-rabbitmq` | 5672, 15672 | mặc định | docker-compose.yml |
| kafka | `relic-kafka` | `127.0.0.1:9092` | mặc định | docker-compose.yml |
| redis | `relic-redis` | 6379 | mặc định | docker-compose.yml |
| mailpit | `relic-mailpit` | 1025, **8025** | `mail` | docker-compose.yml |
| backend | `relic-backend` | **8080** | `app` | docker-compose.yml |
| frontend | `relic-frontend` | **5173** → 80 (Nginx) | `app` | docker-compose.yml |
| notification-db | `infra-notification-db-1` | (không publish) | `distributed` | microservices.yml |
| analytics-db | `infra-analytics-db-1` | (không publish) | `distributed` | microservices.yml |
| notification-service | `infra-notification-service-1` (scale: -2,-3) | (không publish; health 8081 nội bộ) | `distributed` | microservices.yml |
| analytics-service | `infra-analytics-service-1` | (không publish; 8082 nội bộ) | `distributed` | microservices.yml |
| ai-service | `infra-ai-service-1` | (không publish; 8083 nội bộ) | `ai` | microservices.yml |
| prometheus | `infra-prometheus-1` | `127.0.0.1:9090` | `observe` | observability.yml |
| grafana | `infra-grafana-1` | `127.0.0.1:3000` | `observe` | observability.yml |
| jaeger | `infra-jaeger-1` | `127.0.0.1:16686` | `observe` | observability.yml |

> Tên `infra-...-1` đúng khi tên project Compose = `infra` (mặc định theo tên thư mục; không có `COMPOSE_PROJECT_NAME` hay khoá `name:` trong repo — đã kiểm chứng). Backend management port 9090 chỉ là **nội bộ container** (observability đặt `RELIC_MANAGEMENT_PORT=9090`), KHÔNG publish ra host, nên không đụng Prometheus 9090 trên host.

---

## Phụ lục B — Khác biệt giữa kịch bản thuyết trình và CODE (kèm cách sửa)

| # | Kịch bản nói | Thực tế trong code | Sửa cho đúng |
| :-- | :--- | :--- | :--- |
| 1 | Hỏi trợ lý → `mode: AI` ~1–2s | Chỉ ra `AI` khi `RELIC_AI_ENABLED=true` **và** gọi ai-service thành công; mặc định `false` ⇒ luôn `FILTER` (`CollectorAssistant.recommend`) | Bật AI (key Gemini + token ≥32 byte) trước khi demo, hoặc demo FILTER-only |
| 2 | Chạy `infra/seed-demo-orders.ps1` để có đơn mẫu | Script dùng UUID sản phẩm **cứng**, nhưng seed tạo UUID ngẫu nhiên theo slug ⇒ không khớp DB mới, API trả lỗi | Tạo đơn thủ công qua UI (checkout + confirm), hoặc sửa script để tra UUID theo slug trước |
| 3 | `docker stop relic-redis infra-analytics-service-1 infra-ai-service-1` | `relic-redis` đúng; `infra-...` chỉ đúng khi project name = `infra` | Chạy compose **từ thư mục `infra/`**; kiểm tra tên bằng `docker ps` trước khi stop |
| 4 | Dashboard "RELIC Overview" | Tiêu đề thật: **"RELIC V18 – System Overview"** (`relic-overview.json`) | Dùng đúng tên khi nói/điểm |
| 5 | "Trả tiền thật qua VNPay sandbox" ở local | IPN không về được localhost; local chốt đơn qua `confirm-vietqr` hoặc admin confirm | Demo VietQR confirm; QueryDR sandbox chỉ khi bật `VNPAY_RECONCILE_ENABLED` |
| 6 | "13 dịch vụ" (README badge) | Full 5 profile thực tế ~**15** container (3 Postgres + Redis + RabbitMQ + Kafka + backend + frontend + mailpit + 3 microservice + Prometheus + Grafana + Jaeger) | Nói "13 dịch vụ lõi, ~15 container gồm cả observability" |
| 7 | Email xác nhận bất đồng bộ qua backend | Ở profile microservices backend bị ép `RELIC_MAIL_ENABLED=false`; mail do **notification-service** gửi | Đặt `RELIC_MAIL_ENABLED=true` (áp cho worker); xem ở Mailpit 8025 |
| 8 | Chỉ một widget trợ lý | Có **2** nơi hiện `mode:` — `CollectorAssistantPanel` (mục Concierge) và `SupportWidget` (nút chat nổi, `StorefrontEnhancements.tsx`) | Biết trước để chỉ tay đúng chỗ |
| 9 | "Toàn bộ demo chạy ở localhost" (khung cũ của runbook) | Thực tế: mua bán/admin demo trên **VPS** (`docker-compose.staging.yml`: chỉ frontend loopback + reverse proxy TLS; mail tắt; không có observability); chaos/observability/Mailpit ở **local** | Theo bảng "Phân vai: VPS ⇔ Docker local"; mọi URL localhost ở §2.3 là của stack **local** (fallback) |

---

## Phụ lục C — Những điều KHÔNG kiểm chứng được bằng đọc code (cần tự xác nhận)

- **AI thực sự trả `mode: AI` khi bật key** — không chạy được runtime ở đây. Tự xác nhận: sau khi bật AI và up stack, hỏi trợ lý một câu; nếu ra "Gợi ý … bằng Spring AI" là OK. Kiểm nhanh ai-service sống: trong container backend nó gọi `http://ai-service:8083` (health nội bộ `/health`).
- **Link VPS `relic-85-211-248-166.sslip.io` còn sống hay không + đúng domain** — tuỳ thời điểm; domain lấy từ kịch bản thuyết trình. Vì VPS giờ là **sân khấu chính** (xem "Phân vai"), **phải** mở thử trước giờ demo (checklist V1). Còn chạy thì demo trực tiếp; nếu tắt thì chuyển toàn bộ luồng mua bán/admin về **local** (fallback) và nói "đã triển khai và kiểm chứng".
- **`/api` (và `/swagger`) có reachable qua domain VPS không** — backend `8080` không public trên VPS; chỉ đi được nếu frontend reverse-proxy `/api` ra ngoài. Tự xác nhận bằng cách mở thử `…/api/v1/health` hoặc URL return giả mạo qua domain; nếu không được, dùng bản localhost.
- **VNPay env đã cấu hình trên VPS chưa** — quyết định có demo được VNPay sandbox thật trên VPS hay không. Nếu chưa set, chỉ dùng VietQR confirm (an toàn, chạy cả hai nơi).
- **Observability có exposed trên VPS không** — theo `docker-compose.staging.yml` thì staging **không** nạp observability ⇒ gần như chắc chắn không có. Tự xác nhận bằng cách thử mở `…:16686`/`…:3000` qua domain (dự kiến không mở được) và demo Jaeger/Grafana ở **local**.
- **Thời gian build image lần đầu** — phụ thuộc máy/mạng. Tự xác nhận bằng cách chạy `up -d --build` ở nhà ít nhất một lần trước ngày bảo vệ.
- **Mailpit nhận đúng 1 email khi scale 3 worker** — phụ thuộc idempotency runtime; tự xác nhận bằng checklist §4 bước 10.

---

*Nội dung badge README được diễn giải lại cho phù hợp mục đích demo (compliance). Mọi lệnh, đường dẫn, biến môi trường và tên định danh giữ nguyên văn từ repo.*
