<div align="center">

# R E L I C &nbsp; ✳

### **Private Collectible Vault — Limited-Edition E-Commerce Platform**

*Curated · Numbered · Authenticated*

Nền tảng thương mại điện tử ấn bản giới hạn xây dựng theo kiến trúc **Evolutionary Modular Monolith → Microservices**  
(**Spring Boot 4.1 · Spring Modulith 2.1 · Spring AI 2.0 · React 19 · PostgreSQL 17 · Redis 8 · RabbitMQ 4 · Kafka**)

<br/>

<!-- Row 1: Core Backend & Data -->
<p align="center">
  <img src="https://img.shields.io/badge/Java-21-ED8B00?style=for-the-badge&logo=openjdk&logoColor=white" alt="Java 21" />
  <img src="https://img.shields.io/badge/Spring%20Boot-4.1.1-6DB33F?style=for-the-badge&logo=springboot&logoColor=white" alt="Spring Boot 4.1.1" />
  <img src="https://img.shields.io/badge/Spring%20Modulith-2.1.1-6DB33F?style=for-the-badge&logo=spring&logoColor=white" alt="Spring Modulith 2.1.1" />
  <img src="https://img.shields.io/badge/Spring%20AI-2.0.3-6DB33F?style=for-the-badge&logo=spring&logoColor=white" alt="Spring AI 2.0.3" />
  <img src="https://img.shields.io/badge/PostgreSQL-17-4169E1?style=for-the-badge&logo=postgresql&logoColor=white" alt="PostgreSQL 17" />
  <img src="https://img.shields.io/badge/Flyway-V1--V19-CC0200?style=for-the-badge&logo=flyway&logoColor=white" alt="Flyway V1-V19" />
</p>

<!-- Row 2: Distributed Systems, Cache, Payment & Reporting -->
<p align="center">
  <img src="https://img.shields.io/badge/Redis-8%20Fail--Open-DC382D?style=for-the-badge&logo=redis&logoColor=white" alt="Redis 8" />
  <img src="https://img.shields.io/badge/RabbitMQ-4-FF6600?style=for-the-badge&logo=rabbitmq&logoColor=white" alt="RabbitMQ 4" />
  <img src="https://img.shields.io/badge/Apache%20Kafka-Analytics-231F20?style=for-the-badge&logo=apachekafka&logoColor=white" alt="Apache Kafka" />
  <img src="https://img.shields.io/badge/GraphQL-Admin%20Read-E10098?style=for-the-badge&logo=graphql&logoColor=white" alt="GraphQL" />
  <img src="https://img.shields.io/badge/VNPay-IPN%20%2B%20QueryDR-005BAA?style=for-the-badge" alt="VNPay" />
  <img src="https://img.shields.io/badge/JasperReports-7%20PDF-0F172A?style=for-the-badge" alt="JasperReports 7" />
</p>

<!-- Row 3: Frontend, Testing, Security & Cloud Deploy -->
<p align="center">
  <img src="https://img.shields.io/badge/React-19.2-61DAFB?style=for-the-badge&logo=react&logoColor=111111" alt="React 19" />
  <img src="https://img.shields.io/badge/TypeScript-6.0-3178C6?style=for-the-badge&logo=typescript&logoColor=white" alt="TypeScript 6" />
  <img src="https://img.shields.io/badge/Vite-8.3-646CFF?style=for-the-badge&logo=vite&logoColor=white" alt="Vite 8" />
  <img src="https://img.shields.io/badge/Testcontainers-162%20Tests-25A162?style=for-the-badge&logo=docker&logoColor=white" alt="162 Tests" />
  <img src="https://img.shields.io/badge/OpenTelemetry-Prometheus%20%2B%20Grafana-F46800?style=for-the-badge&logo=prometheus&logoColor=white" alt="Observability" />
  <img src="https://img.shields.io/badge/DevSecOps-CodeQL%20%2B%20Trivy-2088FF?style=for-the-badge&logo=githubactions&logoColor=white" alt="DevSecOps" />
</p>

<!-- Row 4: Ba tầng triển khai — cùng một codebase -->
<p align="center">
  <img src="https://img.shields.io/badge/Docker%20Compose-13%20Services-2496ED?style=for-the-badge&logo=docker&logoColor=white" alt="Docker Compose 13 services" />
  <img src="https://img.shields.io/badge/VPS%20Azure-Live%2024%2F7-0078D4?style=for-the-badge&logo=microsoftazure&logoColor=white" alt="VPS Azure" />
  <img src="https://img.shields.io/badge/Cloudflare%20Pages-Edge%20CDN-F38020?style=for-the-badge&logo=cloudflare&logoColor=white" alt="Cloudflare Pages" />
  <img src="https://img.shields.io/badge/Named%20Tunnel-Custom%20Domain-F38020?style=for-the-badge&logo=cloudflare&logoColor=white" alt="Named Tunnel" />
</p>

[Live Demo](#-live-deployments) · [Kiến trúc](#-2-kiến-trúc-hệ-thống) · [Điểm nhấn kỹ thuật](#-4-điểm-nhấn-kỹ-thuật-cốt-lõi) · [Tính năng](#-5-tính-năng-theo-vai-trò) · [Quickstart](#-7-hướng-dẫn-chạy-dự-án) · [Triển khai](#-8-triển-khai-cloud--internet) · [Kiểm thử & CI/CD](#-9-kiểm-thử-tự-động--devsecops) · [ADRs](#-10-tài-liệu-kiến-trúc--adr)

</div>

---

## 🔴 Live Deployments

> **Cùng một codebase — ba mô hình triển khai đang chạy thật trên Internet.**

| Môi trường | Link | Vai trò |
| :--- | :--- | :--- |
| **🖥️ Production (VPS Azure)** | **[relic-85-211-248-166.sslip.io](https://relic-85-211-248-166.sslip.io)** | Full 13 dịch vụ (Core + 3 bounded context đóng gói thành 2 service triển khai `ai` + `worker` (worker chạy notification & analytics) + Postgres×3 + Redis + RabbitMQ + Kafka + Mailpit) trên 1 VM Ubuntu, HTTPS 24/7 |
| **📑 API Docs (Swagger)** | [/swagger-ui.html](https://relic-85-211-248-166.sslip.io/swagger-ui.html) | Tài liệu OpenAPI 3 tương tác, có nút Authorize dán JWT |
| **🌍 Frontend Edge (Cloudflare Pages)** | [relic-vn.pages.dev](https://relic-vn.pages.dev) | Build tĩnh React trên CDN toàn cầu (dual-domain) |
| **🔌 Backend API (Named Tunnel + domain)** | [api.relic-vn.de5.net](https://api.relic-vn.de5.net/api/v1/health) | Cloudflare Named Tunnel + custom domain cho Core API |
| **💻 Local (demo thường)** | `http://localhost:5173` | Docker Compose trên máy dev — xem [Quickstart](#-7-hướng-dẫn-chạy-dự-án) |

**Tài khoản thử:** đăng ký mới trực tiếp, hoặc Google Sign-In. *(Tài khoản admin demo cấp riêng khi bảo vệ.)*

> ⚙️ Backend ở VPS/local cần Docker đang chạy. Frontend Pages là CDN tĩnh, luôn online kể cả khi backend tạm dừng.

---

## Tổng quan

**RELIC** giải quyết các bài toán kỹ thuật khắt khe của thương mại điện tử **vật phẩm sưu tầm bản giới hạn** (số lượng phát hành cố định, chứng nhận xác thực COA kèm mã serial):

- **Không bao giờ bán quá số lượng (Zero Oversell):** Khóa policy theo thứ tự UUID chống deadlock, `Optimistic Lock (@Version)` + `CHECK (reserved <= on_hand)` tại PostgreSQL, tự động hủy giữ chỗ sau 15 phút nếu không thanh toán.
- **Thanh toán an toàn cấp ngân hàng:** Chính sách `Single-Attempt` cho VNPay Sandbox, chỉ chốt đơn qua **IPN có chữ ký HMAC-SHA512** hoặc **QueryDR đối soát định kỳ** (tuyệt đối không tin `returnUrl` từ trình duyệt).
- **Chịu lỗi toàn diện (Graceful Degradation):** Redis Cache **fail-open** về PostgreSQL; RabbitMQ & Kafka dùng **Transactional Outbox** (`FOR UPDATE SKIP LOCKED`); dịch vụ AI (**Spring AI `ChatClient`**) xoay vòng đa API key + **Resilience4j CircuitBreaker**, tự rơi về chế độ lọc `FILTER` khi quá tải.
- **Tiến hóa mượt từ Modular Monolith sang Microservices:** Core giữ ACID bằng **Spring Modulith** (kiểm biên tự động), tách **3 bounded context** (notification, analytics, ai) đóng gói thành **2 service triển khai**: `ai` + `worker` (worker chạy notification & analytics) với **Database-per-Service**.

---

## 🖼 1. Giao diện thực tế (Obsidian & Gold Vault)

### Storefront & Spring AI Concierge — Trải nghiệm nhà sưu tầm
| Trang chủ — Spotlight Showcase (`#/home`) | Kho lưu trữ & Lọc bộ sưu tập (`#/catalog`) |
| :---: | :---: |
| ![RELIC Home](docs/ui-evidence/screenshots/01-home.jpg) | ![RELIC Catalog](docs/ui-evidence/screenshots/02-catalog.jpg) |
| **Hồ sơ ấn bản & Chứng thực (`#/product/:slug`)** | **Cố vấn sưu tầm riêng — Spring AI (`mode: AI`)** |
| ![RELIC Product Detail](docs/ui-evidence/screenshots/03-product-detail.jpg) | ![RELIC Spring AI Concierge](docs/ui-evidence/screenshots/ai-collector-assistant.jpg) |

### Admin Back Office Suite — Vận hành trọn vòng đời
| Tổng quan Quản trị — 6 KPI trực tiếp (`#/admin`) | Kho hàng — `on_hand` / `reserved` / `available` & Restock (`#/admin/inventory`) |
| :---: | :---: |
| ![RELIC Admin Dashboard](docs/ui-evidence/screenshots/admin-01-dashboard.jpg) | ![RELIC Admin Inventory](docs/ui-evidence/screenshots/admin-03-inventory.jpg) |
| **Chi tiết Đơn hàng — Buyer, Timeline & Thanh toán (`#/admin/orders`)** | **Quản lý Người dùng — Lọc, Merchant 2 chiều & Khoá tài khoản (`#/admin/users`)** |
| ![RELIC Order Modal](docs/ui-evidence/screenshots/admin-05-order-modal.jpg) | ![RELIC Admin Users](docs/ui-evidence/screenshots/admin-06-users.jpg) |

*(Xem trọn bộ 30 ảnh kiểm chứng Desktop, Mobile và toàn bộ 11 màn hình Admin tại [docs/ui-evidence/README.md](docs/ui-evidence/README.md).)*

---

## 🏛 2. Kiến trúc hệ thống

```mermaid
flowchart TB
    classDef edge fill:#1e293b,stroke:#64748b,color:#f8fafc
    classDef core fill:#422006,stroke:#d97706,color:#fef3c7
    classDef data fill:#0f172a,stroke:#38bdf8,color:#e0f2fe
    classDef svc fill:#052e16,stroke:#22c55e,color:#dcfce7
    classDef obs fill:#2e1065,stroke:#a855f7,color:#f3e8ff

    User(["Người dùng / Admin"]):::edge --> FE["Frontend · React 19 + Vite 8<br/>(Cloudflare Pages / Nginx :5173)"]:::edge
    FE -->|REST · GraphQL · JWT| Proxy["VPS Reverse Proxy (TLS)"]:::edge
    Proxy --> Core

    subgraph Core["Core Backend · Spring Boot 4.1 + Spring Modulith (:8080)"]
        direction LR
        M1["Catalog · Drops · COA<br/>Inventory (@Version Lock)"]:::core
        M2["Cart · Ordering · Outbox<br/>Expiry Job (15m)"]:::core
        M3["Identity (JWT · Google · RBAC)<br/>Payment (VNPay IPN · QueryDR)"]:::core
        M4["Admin Dashboard<br/>JasperReports PDF"]:::core
    end

    Core --> PG[("PostgreSQL 17<br/>Flyway V1–V19")]:::data
    Core -.->|Read Cache · Fail-Open| Redis[("Redis 8")]:::data
    Core -->|Outbox| RMQ[["RabbitMQ 4"]]:::data
    Core -->|Outbox · SKIP LOCKED| Kafka[["Apache Kafka"]]:::data
    Core -.->|Circuit Breaker + Token| AI["AI Service (:8083)<br/>Spring AI · 9 Keys"]:::svc
    Core -.->|OTLP · Metrics| Obs["Prometheus · Grafana<br/>Jaeger"]:::obs

    RMQ --> Notif["Notification Service (:8081)"]:::svc
    Notif --> NotifDB[("notification-db")]:::data
    Notif --> Mail["SMTP / Mailpit (:8025)"]:::svc

    Kafka --> Ana["Analytics Service (:8082)"]:::svc
    Ana --> AnaDB[("analytics-db")]:::data

    AI -->|OpenAI Compat| Gemini["Gemini 2.5 Flash"]:::svc
```

---

## 🛠 3. Công nghệ sử dụng (Tech Stack)

| Lớp / Thành phần | Công nghệ & Phiên bản thực tế |
|---|---|
| **Core Backend** | Java 21, Spring Boot `4.1.1`, Spring Modulith `2.1.1`, Spring Web MVC, Spring Data JPA, Spring Validation |
| **Security & Auth** | Spring Security OAuth2 Resource Server (Stateless JWT `HS256`), Google ID Token Verification, `@PreAuthorize` RBAC (`CUSTOMER`, `MERCHANT`, `ADMIN`), Constant-time Service Token (`MessageDigest.isEqual`) |
| **Database & Migration** | PostgreSQL 17 (`postgres:17-alpine`), Flyway (`V1` → `V19`), Database-per-Service (`relic`, `relic_notification`, `relic_analytics`) |
| **Cache & Messaging** | Redis 8 (Typed Jackson JSON Serializer, SHA-256 Search Key, Fail-Open), RabbitMQ 4 (Publisher Confirms), Apache Kafka (Partition Key `productId`), Transactional Outbox |
| **AI Microservice** | **Spring AI `2.0.3`** (`spring-ai-starter-model-openai` — `OpenAiChatModel` + `ChatClient` per-key + `NoOpTemplateRenderer`), Gemini 2.5 Flash (`reasoning_effort=none`), `KeyRotator` đa key, Resilience4j CircuitBreaker `2.3.0` |
| **Query, Payment & PDF** | Spring GraphQL (Admin Catalog Read-Model + Depth/Page Limits), VNPay Gateway `2.1.0` (`HMAC-SHA512`, IPN, QueryDR), VietQR (`vietqr 1.2.0`), JasperReports `7.0.6` (PDF Unicode) |
| **API Docs** | SpringDoc OpenAPI 3 — Swagger UI (`/swagger-ui.html`, `/v3/api-docs`) có nút Authorize dán JWT Bearer, tắt được trên production qua `SWAGGER_ENABLED` |
| **Frontend** | React `19.2`, TypeScript `6.0`, Vite `8.3`, Oxlint `1.81`, Playwright `1.65`, Cloudflare Wrangler `4` |
| **Observability** | Spring Boot Actuator (cổng quản trị tách biệt), Micrometer Prometheus, OpenTelemetry OTLP, Grafana Dashboards + Alert Rules |
| **Testing & DevSecOps** | JUnit 5, Mockito, **Testcontainers** (PostgreSQL, Redis, RabbitMQ, Kafka), `ModularArchitectureTest`, GitHub Actions (`ci.yml`, `codeql.yml`, `release.yml`), **Trivy** container vulnerability gate |

---

## ⚡ 4. Điểm nhấn kỹ thuật cốt lõi

<details>
<summary><b>1. Atomic Checkout, Chống Deadlock & Chống Oversell</b></summary>

- `OrderingService.checkout()` khóa `LimitedEditions` policy theo **thứ tự UUID tăng dần** để triệt tiêu deadlock khi nhiều người mua chéo sản phẩm.
- Giá và tính hợp lệ sản phẩm được **revalidate trực tiếp từ PostgreSQL** (bỏ qua Redis cache); nếu giá đổi so với giỏ → trả `409 ORDER_PRICE_CHANGED`, không tự ý trừ tiền giá mới.
- `InventoryService` dùng `@Version` Optimistic Lock kết hợp `saveAndFlush()` + DB constraint `CHECK (reserved <= on_hand)` cho 4 thao tác: `reserve`, `commit`, `release`, `restock`.
- `OrderReservationExpiryJob` tự động hủy các đơn chưa thanh toán quá 15 phút và hoàn trả `reserved` (nhưng tuyệt đối không tự hủy đơn đã bắt đầu VNPay).

</details>

<details>
<summary><b>2. Thanh toán VNPay Sandbox — IPN & Đối soát QueryDR</b></summary>

- Khi khách bắt đầu thanh toán VNPay, đơn chuyển sang trạng thái khóa `online_payment_started = true` (**Single-Attempt**): cả khách và admin đều không được confirm/cancel thủ công trong lúc đang chờ cổng thanh toán.
- `GET /api/v1/payments/vnpay/return` chỉ xác minh chữ ký để hiển thị UI — **không bao giờ thay đổi trạng thái đơn/kho**.
- Chỉ `GET /api/v1/payments/vnpay/ipn` (xác thực HMAC-SHA512 + khớp `amountVnd`) hoặc `VnpayReconciliationJob` (QueryDR) mới được `settleOnlinePayment()`.
- `VnpayReconciliationJob` **claim & commit trước khi gọi HTTP**, chạy trên executor riêng để không giữ DB lock và không làm nghẽn scheduler khác.

</details>

<details>
<summary><b>3. Redis Fail-Open Storefront Cache vs PostgreSQL Truth</b></summary>

- Tách 3 cache với TTL và typed JSON serializer riêng: `catalog-search-v1` (canonical SHA-256 key), `catalog-product-v1`, `catalog-collections-v1` (không cache `null`).
- `CatalogAdminService` tự động `@CacheEvict` khi Admin tạo/sửa/lưu trữ/kích hoạt lại sản phẩm.
- Khi Redis gặp sự cố, `LoggingCacheErrorHandler` ghi log cảnh báo và **fail-open** đọc thẳng PostgreSQL (có test riêng `CatalogRedisFailOpenIntegrationTest`).

</details>

<details>
<summary><b>4. Transactional Outbox + RabbitMQ & Kafka</b></summary>

- Mọi sự kiện `OrderPlaced`, `OrderConfirmed`, `OrderCancelled`, `ConfirmedProductUnits` được ghi vào bảng outbox **trong cùng transaction** của `OrderingService` (`Propagation.MANDATORY`) — loại bỏ lỗi Dual Write.
- `AnalyticsKafkaPublisher` dùng `SELECT ... FOR UPDATE SKIP LOCKED` hỗ trợ đa replica, gửi theo key `productId`, đánh dấu `published_at` sau ACK, kèm exponential backoff.
- Consumer ở cả monolith lẫn `services/worker` đều idempotent theo `event_id`.

</details>

<details>
<summary><b>5. Microservice AI dùng Spring AI thật + Xoay đa Key + Timeout Ladder</b></summary>

- `services/ai` dùng `OpenAiChatModel` + `ChatClient` + `NoOpTemplateRenderer` của **Spring AI 2.0.3**, dựng pool `ChatClient` theo từng API key (`RELIC_AI_KEYS`) qua `AiClientConfig.ChatClientFactory`.
- Tắt thinking (`reasoning_effort = "none"`) để Gemini 2.5 Flash phản hồi ~1–2s; tắt retry nội bộ SDK (`maxRetries(0)`) để `GeminiRankClient` + `KeyRotator` tự xử lý: `429` → xoay key ngay; `5xx` → backoff `300ms/800ms` rồi xoay + cooldown; `401/403` → loại key khỏi phiên; hết key → `503` → Core fallback `FILTER`.
- **Timeout Ladder đồng bộ:** `10s` (mỗi call Gemini) < `13s` (budget AI service) < `14s` (read timeout Core) < `16s` (`AbortSignal` Frontend).
- **Chống Prompt Injection & Hallucination 2 lớp:** Core lọc sẵn tối đa 24 ứng viên thật từ PostgreSQL; AI chỉ trả `<= 3 UUID` và bị kiểm tra chéo ở cả `SelectionParser` lẫn `CollectorAssistant.verify()`.

</details>

---

## 🧩 5. Tính năng theo vai trò

### Khách hàng (`CUSTOMER`)
- Đăng ký / Đăng nhập mật khẩu hoặc **Google Sign-In** (hỗ trợ liên kết tài khoản Google tường minh).
- Duyệt kho lưu trữ, tìm kiếm, lọc bộ sưu tập, xem lịch Drop giới hạn, đồng bộ tồn kho live theo batch (`/api/v1/inventory/batch`).
- **Trợ lý AI Collector Assistant** gợi ý vật phẩm theo sở thích và ngân sách VND (hiển thị rõ `mode: AI` / `FILTER`).
- Giỏ hàng (hỗ trợ giỏ khách vãng lai tự động gộp khi đăng nhập), đặt hàng giữ chỗ 15 phút, thanh toán **VNPay Sandbox** hoặc **VietQR**, hủy đơn chờ xác nhận.
- Theo dõi hộp thư thông báo giao dịch (`#/notices`) và tải **Chứng nhận xác thực COA dạng PDF** kèm mã serial độc bản (`#/certificates`).

### Người bán / Vận hành (`MERCHANT` & `ADMIN`)
- **Dashboard Tổng quan (`#/admin`):** 6 thẻ KPI trực tiếp (doanh thu `CONFIRMED` tách theo currency, phân bố đơn theo trạng thái, sản phẩm active/archived, người dùng, drop đang mở, giao dịch VNPay chờ đối soát) + danh sách nhanh đơn chờ xử lý & cảnh báo tồn kho thấp.
- **Quản lý Sản phẩm 2 chiều (`#/admin/products`):** Tạo mới, **Sửa thông tin** (`PUT`), **Lưu trữ** (`ARCHIVED`) và **Kích hoạt lại** (`POST /activate` → `ACTIVE`), tự động evict cache.
- **Quản lý Kho (`#/admin/inventory`):** Hiển thị rõ `on_hand / reserved / available` + trạng thái kho, khởi tạo tồn kho và **Nhập thêm hàng (`POST /restock`)** giữ nguyên invariant `editionSize` & `@Version`.
- **Quản lý Đơn hàng sâu (`#/admin/orders`):** Lọc theo trạng thái, phân trang 2 bước, modal **Chi tiết đơn** hiển thị vật phẩm, thông tin người mua (`buyerEmail`), timeline trạng thái và chi tiết giao dịch VNPay / VietQR, xác nhận hoặc hủy đơn.
- **Quản lý Drop, Catalog GraphQL & Analytics:** Tạo lịch phát hành giới hạn (`#/admin/drops`), xem tổng quan Catalog qua GraphQL (`#/admin/catalog-dashboard`), xem xu hướng Kafka Analytics (`#/admin/analytics`).

### Quản trị cấp cao (`ADMIN`)
- **Quản lý Người dùng 2 chiều (`#/admin/users`):** Tìm kiếm theo email, lọc theo vai trò/trạng thái, phân trang, **Cấp / Gỡ quyền `MERCHANT`** (luôn giữ `CUSTOMER`, bảo vệ tài khoản `ADMIN`), **Khóa / Mở khóa tài khoản (`ACTIVE ↔ SUSPENDED`)** chặn đăng nhập ngay lập tức.
- **Báo cáo PDF (`#/admin/reports`):** Xuất báo cáo doanh thu theo khoảng ngày và báo cáo hiệu suất từng Drop bằng **JasperReports 7**.
- **Đối soát VNPay (`#/admin/payments`):** Theo dõi hàng đợi giao dịch `PENDING` và lịch chạy QueryDR tiếp theo.

---

## 📁 6. Cấu trúc dự án

```text
relic/
├── backend/                        # Core Modular Monolith (Spring Boot 4.1 + Spring Modulith 2.1)
│   ├── src/main/java/com/relic/
│   │   ├── catalog/                # Sản phẩm, Bộ sưu tập, Drops, Certificates, GraphQL, Redis Cache, AI Client
│   │   ├── inventory/              # Tồn kho (@Version optimistic lock), reserve/commit/release/restock
│   │   ├── cart/                   # Giỏ hàng + snapshot giá
│   │   ├── ordering/               # Checkout nguyên tử, vòng đời đơn, Expiry Job, Báo cáo doanh thu
│   │   ├── identity/               # JWT HS256, Google OAuth, RBAC, Quản trị user (ACTIVE/SUSPENDED)
│   │   ├── payment/                # VNPay Sandbox (HMAC, IPN, QueryDR Reconciliation), VietQR
│   │   ├── notification/           # Outbox + RabbitMQ + SMTP Email
│   │   ├── analytics/              # Outbox SKIP LOCKED + Kafka + Trending read-model
│   │   ├── dashboard/              # Read-only Admin Dashboard Summary API
│   │   ├── reporting/              # JasperReports 7 PDF engine
│   │   └── config/                 # SecurityConfig, Resilience4j RemoteCallGuard, GraphQL Limits
│   └── src/main/resources/db/migration/   # Flyway V1 -> V19
├── services/
│   ├── ai/                         # AI Microservice (:8083) — Spring AI 2.0.3 ChatClient + KeyRotator
│   └── worker/                     # Distributed Workers — Notification (:8081) & Analytics (:8082)
├── frontend/                       # React 19 + TypeScript 6 + Vite 8 (Storefront + Admin Suite + nginx.conf)
├── infra/                          # Docker Compose (local / microservices / observability / staging VPS)
│   ├── observability/              # Prometheus, Alert rules, Grafana dashboards & provisioning
│   └── v16_*.py / v19_*.py / v20_*.py  # Automation scripts: cutover, deploy, smoke & acceptance tests
├── docs/                           # Báo cáo đồ án, Architecture, API specs, Resilience demo & 7 ADRs
└── .github/workflows/              # ci.yml, codeql.yml, release.yml (Trivy HIGH/CRITICAL gate)
```

---

## 🚀 7. Hướng dẫn chạy dự án

### Cách A — Chạy toàn bộ bằng Docker Compose (nhanh nhất)
```powershell
cd infra
if (-not (Test-Path .env)) { Copy-Item .env.example .env }
docker compose --profile app --profile mail up -d --build
```
- **Frontend UI:** `http://localhost:5173`
- **Backend Health:** `http://localhost:8080/api/v1/health`
- **RabbitMQ Management:** `http://localhost:15672`
- **Mailpit Webmail:** `http://localhost:8025`

### Cách B — Chạy chế độ Microservices đầy đủ + Spring AI + Observability
```powershell
cd infra
docker compose -f docker-compose.yml -f docker-compose.microservices.yml -f docker-compose.observability.yml `
  --profile app --profile distributed --profile ai --profile mail --profile observability up -d --build
```
| Dịch vụ | Cổng | Vai trò |
|---|---|---|
| `backend` (Core) | `8080` | Giao dịch cốt lõi (REST + GraphQL) |
| `notification-service` | `8081` | Worker tiêu thụ RabbitMQ + `notification-db` |
| `analytics-service` | `8082` | Worker tiêu thụ Kafka + `analytics-db` |
| `ai-service` (Spring AI) | `8083` | Xếp hạng AI xoay đa key Gemini |
| `prometheus` / `grafana` | `9090` / `3000` | Giám sát metrics & cảnh báo |

### Cách C — Phát triển trực tiếp trên Host (Backend + Frontend)
Xem hướng dẫn chi tiết nạp biến môi trường PowerShell, thiết lập Google Login và tunnel VNPay Sandbox tại [QUICKSTART.md](QUICKSTART.md).

---

## 🌐 8. Triển khai Cloud / Internet

### Bản demo đang chạy (VPS Azure — single-domain HTTPS)

> 🔗 **Live:** [`https://relic-85-211-248-166.sslip.io`](https://relic-85-211-248-166.sslip.io) · Swagger: [`/swagger-ui.html`](https://relic-85-211-248-166.sslip.io/swagger-ui.html)

- Toàn bộ **13 dịch vụ** (Core + 3 bounded context đóng gói thành 2 service triển khai `ai` + `worker` (worker chạy notification & analytics) + PostgreSQL×3 + Redis + RabbitMQ + Kafka + Mailpit) chạy bằng Docker Compose trên **1 VM Azure (Ubuntu, ~2.4/8 GB RAM)**.
- HTTPS tự động qua `sslip.io` + reverse proxy TLS; frontend tĩnh và API cùng domain (nginx proxy `/api/`).
- **VNPay Sandbox IPN thật** gọi trực tiếp về domain HTTPS công khai → đơn tự chốt `SUCCEEDED → CONFIRMED` + cấp COA.
- **Spring AI** xoay 9 Gemini key; Google Sign-In cấu hình Authorized Origin cho domain VPS.

### Mô hình thiết kế sẵn (Dual-Domain: Frontend Edge + Backend API)

RELIC cũng được thiết kế sẵn cho mô hình triển khai tách biệt **2 tên miền (Frontend Edge + Backend API VPS)**:

- **Domain Frontend (Cloudflare):** Build tĩnh `frontend/dist` triển khai lên **Cloudflare Pages / Wrangler** (`VITE_API_BASE_URL` trỏ về domain API, không chứa bất kỳ secret nào ở client).
- **Domain API (VPS Staging — [infra/docker-compose.staging.yml](infra/docker-compose.staging.yml)):**
  - Các hạ tầng lõi (`postgres`, `redis`, `rabbitmq`, `kafka`, `mailpit`) đóng toàn bộ port public (`ports: !reset []`), chỉ giao tiếp trong mạng nội bộ Docker.
  - Reverse Proxy trên VPS xử lý TLS/HTTPS và điều hướng traffic vào Core API; cổng Actuator quản trị (`RELIC_MANAGEMENT_PORT`) cô lập nội bộ, không mở ra Internet.
  - Hỗ trợ VNPay Sandbox IPN thật gọi trực tiếp qua HTTPS domain API + xoay 9 API key Gemini (`RELIC_AI_KEYS`) ở `ai-service`.
  - Release tự động qua [release.yml](.github/workflows/release.yml) + [infra/v19_deploy.py](infra/v19_deploy.py) theo đúng image digest đã qua quét **Trivy**.

---

## 🧪 9. Kiểm thử tự động & DevSecOps

### Chạy kiểm thử cục bộ
> Badge "162 Tests" là tổng số phương thức `@Test` trên toàn repo; các con số 136/14 dưới đây là số test chạy theo từng profile/module.
```powershell
# 1. Core Backend (136 tests — Testcontainers PostgreSQL 17, Redis 8, RabbitMQ 4, Kafka + Spring Modulith)
cmd /c "backend\mvnw.cmd -f backend\pom.xml test"

# 2. AI Microservice (14 tests — Mock HTTP server kiểm chứng Spring AI ChatClient + KeyRotator 429/503/401)
cmd /c "backend\mvnw.cmd -f services\ai\pom.xml clean test"

# 3. Frontend (Oxlint + TypeScript strict check + Vite production build)
cd frontend
npm run lint
npm run build

# 4. Frontend E2E (Playwright — luồng storefront, đăng ký/đăng nhập, giỏ hàng & checkout)
#    Yêu cầu backend + frontend đang chạy; E2E_BASE_URL mặc định http://localhost:5173
cd frontend
npx playwright install chromium
npm run test:e2e
```

### Đường ống CI / DevSecOps ([.github/workflows/](.github/workflows/))
| Workflow | Nhiệm vụ |
|---|---|
| [ci.yml](.github/workflows/ci.yml) | Chạy toàn bộ Backend Testcontainers suite, Frontend session tests + `oxlint` + `tsc -b` + `vite build`, và smoke test Microservices V16 |
| [codeql.yml](.github/workflows/codeql.yml) | Phân tích tĩnh bảo mật mã nguồn Java & TypeScript/JavaScript |
| [release.yml](.github/workflows/release.yml) | Build 4 container images (`core`, `worker`, `ai`, `frontend`), quét lỗ hổng **Trivy** (chặn mọi lỗ hổng `HIGH`/`CRITICAL`) trước khi phát hành & triển khai VPS |

---

## 📚 10. Tài liệu Kiến trúc & ADR

- **Tổng quan & Vận hành:** [docs/architecture.md](docs/architecture.md) · [docs/module-map.md](docs/module-map.md) · [docs/BAO_CAO_DO_AN.md](docs/BAO_CAO_DO_AN.md) · [docs/DEMO_RESILIENCE.md](docs/DEMO_RESILIENCE.md) · [QUICKSTART.md](QUICKSTART.md)
- **Hợp đồng API & Tích hợp:** [docs/identity-api.md](docs/identity-api.md) · [docs/cart-api.md](docs/cart-api.md) · [docs/ordering-api.md](docs/ordering-api.md) · [docs/google-login.md](docs/google-login.md) · [docs/vietqr-payment.md](docs/vietqr-payment.md) · [docs/cache.md](docs/cache.md) · [docs/events.md](docs/events.md)
- **Architectural Decision Records (ADRs):**
  - [ADR-0001: Modular Monolith](docs/adr/0001-modular-monolith.md)
  - [ADR-0002: Real PostgreSQL & Optimistic Inventory](docs/adr/0002-real-postgres-and-optimistic-inventory.md)
  - [ADR-0003: Identity JWT & RBAC](docs/adr/0003-identity-jwt-and-rbac.md)
  - [ADR-0004: Cart Ownership & Price Snapshot](docs/adr/0004-cart-ownership-and-price-snapshot.md)
  - [ADR-0005: Ordering Atomic Checkout](docs/adr/0005-ordering-atomic-checkout.md)
  - [ADR-0006: Domain Events & Persistent Publication Registry](docs/adr/0006-domain-events-and-persistent-publication-registry.md)
  - [ADR-0008: Redis Catalog Read Cache](docs/adr/0008-redis-catalog-read-cache.md)

---

## 📏 11. Quy tắc vàng kiến trúc (Golden Rules)

1. **Ranh giới module nghiêm ngặt:** Không import Entity/Repository của module khác; giao tiếp qua public interface (`CatalogProducts`, `InventoryOperations`, `IdentityContext`, `IdentityEmailDirectory`, `OrderPayments`) và kiểm chứng tự động bằng `ModularArchitectureTest`.
2. **PostgreSQL là nguồn sự thật duy nhất:** Redis chỉ phục vụ read-model storefront; mọi giao dịch giá và tồn kho đều đối chiếu trực tiếp PostgreSQL.
3. **Không gọi HTTP/Broker khi đang giữ khóa DB:** Notification và Analytics đi qua Transactional Outbox; QueryDR VNPay commit claim trước khi gọi HTTP.
4. **Flyway bất biến:** Không sửa migration đã phát hành; mọi thay đổi schema tạo file `V<next>__*.sql` mới (hiện đến `V19`).
5. **Tiền tệ & Thời gian chuẩn:** Tiền dùng `BigDecimal` và không bao giờ cộng lẫn nhiều loại tiền tệ; mọi mốc thời gian dùng `Instant` (UTC).
6. **Không tin đầu vào phía Client hay đầu ra tự do từ LLM:** Mọi quyền hạn kiểm soát bằng `@PreAuthorize` ở tầng Service; mọi UUID do AI đề xuất phải qua 2 lớp đối chiếu danh sách ứng viên gốc.
7. **Không rò rỉ bí mật:** Mọi secret (`JWT`, `VNPay`, `RELIC_AI_KEYS`, `DB`) chỉ truyền qua biến môi trường, không lưu trong mã nguồn hay biến `VITE_*`.
