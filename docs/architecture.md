# RELIC Architecture Baseline

## 1. Kiến trúc hiện tại

RELIC dùng **modular monolith**: một Spring Boot application, một PostgreSQL database và một deployment unit, nhưng domain được chia theo business capability.

```text
com.relic
├── catalog        # V1: product/collection + public product reference contract
├── inventory      # V2: stock/reservation counters + optimistic locking
├── identity       # V3: account + JWT + RBAC + IdentityContext
├── cart           # V4: owner-scoped cart + price snapshot + optimistic lock
├── ordering       # V5: atomic checkout + transaction snapshot + order state machine
├── payment        # VNPay sandbox, callback/IPN và reconciliation
├── notification   # event/outbox, in-app notice và Spring Mail
├── analytics      # event tracking và xu hướng sản phẩm
└── reporting      # package kỹ thuật JasperReports/PDF
```

Spring Modulith chạy ở chế độ `explicitly-annotated`, vì vậy chỉ package có `@ApplicationModule` mới được xem là business module. Các package kỹ thuật như `config` và health endpoint không làm nhiễu module graph.

## 2. Quy tắc module

Mỗi module khi bắt đầu có code nên đi theo cấu trúc tối thiểu:

```text
<module>/
├── api/             # HTTP adapter; không tự động là public API giữa module
├── application/     # use case / orchestration
├── domain/          # entity, value object, business invariant
└── infrastructure/  # JPA repository, adapter kỹ thuật
```

Public contract cho **module khác** nằm ở package gốc của module hoặc một `@NamedInterface` được khai báo rõ.

Ví dụ V2:

```text
com.relic.catalog.CatalogProducts       # public module contract
com.relic.catalog.application.*         # internal
com.relic.catalog.domain.*              # internal
com.relic.catalog.infrastructure.*      # internal
```

Inventory được phép phụ thuộc `catalog`, nhưng chỉ qua `CatalogProducts`. Spring Modulith architecture test sẽ fail nếu Inventory import `Product`, `ProductRepository` hoặc implementation nội bộ khác của Catalog.

### Boundary quan trọng

- `catalog`: mô tả thứ đang bán; không sở hữu stock.
- `inventory`: stock, reservation counters, chống oversell.
- `cart`: ý định mua tạm thời của customer.
- `ordering`: snapshot giao dịch và vòng đời order.
- `payment`: adapter/payment state, không điều khiển order bằng cách sửa DB trực tiếp.
- `notification`: side effect sau nghiệp vụ, ưu tiên event khi triển khai.

## 3. Database ownership

Hiện vẫn dùng một PostgreSQL schema vật lý. Ownership là **logic theo module**, chưa tách database.

- Flyway là nguồn sự thật của schema.
- Hibernate dùng `ddl-auto=validate`, không tự tạo/sửa bảng.
- `V1__create_catalog_schema.sql` thuộc Catalog.
- `V2__create_inventory_schema.sql` thuộc Inventory.
- Demo data local được seed bằng component `@Profile("local")`, không nhét vào migration production.

### Vì sao `inventory_items.product_id` chưa có FK sang `products`?

V2 cố ý coi `product_id` là opaque UUID và xác nhận product qua public `CatalogProducts` contract. Mục tiêu là giữ dependency module ở code rõ ràng, thay vì để Inventory âm thầm đọc bảng Catalog.

Trade-off: database không tự ngăn orphan inventory nếu product bị hard-delete. RELIC hiện nên **archive product thay vì hard-delete**. Nếu sau này nhóm quyết định ưu tiên referential integrity vật lý hơn khả năng tách module, có thể thêm FK bằng ADR/migration riêng.

## 4. Catalog vertical slice

Luồng đọc:

```text
HTTP GET /api/v1/products
        ↓
CatalogController
        ↓
CatalogQueryService
        ↓
ProductRepository
        ↓
PostgreSQL
```

API hiện có:

- `GET /api/v1/products`
- `GET /api/v1/products/{slug}`
- `GET /api/v1/collections`

Filter `products`:

- `q`
- `collection`
- `minPrice`
- `maxPrice`
- `page`
- `size` (1..48)
- `sort`: `NEWEST`, `PRICE_ASC`, `PRICE_DESC`, `NAME_ASC`

V2 bổ sung `CatalogProducts` làm public contract nội bộ. Inventory dùng `ProductReference` tối thiểu (`id`, edition metadata); V4 bổ sung `SellableProduct` cho Cart với slug/name/price/currency. JPA entity vẫn không thoát khỏi Catalog.

## 5. Inventory V2

Bảng:

```text
inventory_items
├── id
├── product_id        unique
├── on_hand
├── reserved
├── version            optimistic lock token
├── created_at
└── updated_at
```

Invariant:

```text
on_hand >= 0
reserved >= 0
reserved <= on_hand
available = on_hand - reserved
```

Ý nghĩa thao tác:

```text
reserve(q)  -> reserved += q
release(q)  -> reserved -= q
commit(q)   -> reserved -= q; on_hand -= q
```

Ở thời điểm V2, Inventory mới quản lý counter và optimistic lock. Ordering sau đó bổ sung reservation gắn với đơn; V9 thêm thời hạn giữ hàng và chính sách hết hạn.

### Anti-oversell

`InventoryItem.version` dùng JPA `@Version`.

Hai transaction cùng đọc:

```text
stock = 1, reserved = 0, version = 0
```

cùng reserve 1. Transaction thắng UPDATE version `0 -> 1`; transaction còn lại UPDATE với `where version = 0` và bị optimistic-lock reject. Không có lost update và `reserved` không thể thành 2.

Database còn có check constraint `reserved <= on_hand` làm hàng rào cuối cùng.

## 6. Integration-test baseline

V2 thêm Testcontainers PostgreSQL thay cho H2/mock database.

```text
JUnit / @ApplicationModuleTest
        ↓
Spring Boot @ServiceConnection
        ↓
postgres:17-alpine
        ↓
Flyway V1 + V2
        ↓
Hibernate ddl-auto=validate
        ↓
real repository/query/transaction
```

`PostgresTestcontainersConfiguration` dùng đúng PostgreSQL 17 như `infra/docker-compose.yml`.

### Catalog integration test chứng minh

- container thật chạy PostgreSQL 17;
- Flyway V1 và V2 đã apply;
- Hibernate mapping hợp schema;
- JPQL search chạy trên PostgreSQL thật;
- lazy `ProductCollection` được map đúng trong transaction;
- public `CatalogProducts` contract không leak entity.

### Inventory integration test chứng minh

- edition limit được enforce;
- reserve/release/commit giữ invariant;
- hai buyer tranh một món chỉ có một reservation thắng;
- deterministic stale-version test ép hai transaction cùng đọc một version rồi xác nhận PostgreSQL/JPA reject update thứ hai.

> Integration tests cần Docker/Podman tương thích Testcontainers. Unit/controller tests không cần database container.

## 7. Hàng rào kiến trúc

`ModularArchitectureTest` gọi `ApplicationModules.verify()`.

Build sẽ fail khi:

- module graph có cycle;
- module truy cập internal package của module khác;
- dependency vượt `allowedDependencies` đã khai báo.

Inventory hiện khai báo:

```text
allowedDependencies = "catalog"
```

Nó không có quyền phụ thuộc Cart/Ordering/Payment.

## 8. Lịch sử roadmap sau V2

Danh sách dưới đây ghi lại thứ tự mở rộng ban đầu; các capability tương ứng đã được triển khai ở những phiên bản tiếp theo.

1. Inventory reservation identity + expiry/TTL ở checkout.
2. Ordering + price snapshot + state transitions.
3. Domain event nội bộ giữa Ordering / Inventory / Notification.
4. Persistent event publication / RabbitMQ khi có async use-case thật.
5. Redis khi catalog/query có cache use-case đo được.
6. Batch/JasperReports cho import/report/invoice.

Không tách microservice trước khi modular monolith đã có boundary và luồng nghiệp vụ đủ trưởng thành.


## V3 — Identity / Authentication / RBAC

Identity giờ là business module thật, không còn package placeholder.

```text
POST /api/v1/auth/register ─┐
POST /api/v1/auth/login    ─┼─> IdentityAuthenticationService
                            │      ├─> PasswordEncoder
                            │      ├─> user_accounts / user_account_roles
                            │      └─> JwtTokenService
Bearer JWT -----------------┘
        ↓
Spring Security Resource Server
        ↓
IdentityContext (public module contract)
        ↓
Cart được triển khai ở V4 và Ordering ở V5; cả hai dùng IdentityContext làm public contract.
```

RBAC hai lớp:

- request layer: endpoint public/protected;
- service layer: `@PreAuthorize`, ví dụ admin account listing.

`IdentityContext` cố ý che Spring Security khỏi domain module khác để ownership không bị framework coupling.

## V4 — Cart + ownership

Cart giờ là business module thật và phụ thuộc đúng hai public contract:

```text
IdentityContext ─────┐
                     ├──> Cart
CatalogProducts ─────┘
```

Cart **không** phụ thuộc Inventory. Thêm sản phẩm vào giỏ chỉ thể hiện ý định mua; chưa giữ stock.
Reservation sẽ xuất hiện ở checkout/Ordering để tránh người dùng giữ hàng chỉ bằng cách bỏ vào cart.

### Ownership

Owner không bao giờ lấy từ request body/path:

```text
Bearer JWT
   ↓
IdentityContext.requireCurrentActor()
   ↓
ownerId
   ↓
find cart by ownerId + ACTIVE
```

Vì vậy API không có endpoint dạng `/users/{userId}/cart`; client không có trường `ownerId` để sửa thành account khác.

### Cart aggregate

```text
carts
├── id
├── owner_id
├── status
├── version          # optimistic lock token
├── created_at
└── updated_at

cart_items
├── id
├── cart_id
├── product_id
├── product_slug     # snapshot
├── product_name     # snapshot
├── unit_price       # snapshot tạm thời
├── currency
└── quantity
```

`Cart` là aggregate root. Item mutation luôn đi qua Cart để `@Version` bảo vệ lost update giữa hai request cùng sửa một giỏ.
Database còn có partial unique index bảo đảm mỗi owner chỉ có tối đa một `ACTIVE` cart.

### Price snapshot không phải Order price

V4 snapshot tên/slug/giá khi add hoặc update quantity để cart có read-model ổn định.
Đây **không phải giá giao dịch cuối cùng**. V5 Ordering phải hỏi Catalog lại trước checkout và chụp price snapshot riêng vào Order.

### API V4

- `GET /api/v1/cart`
- `POST /api/v1/cart/items`
- `PUT /api/v1/cart/items/{productId}`
- `DELETE /api/v1/cart/items/{productId}`
- `DELETE /api/v1/cart`

Tất cả endpoint Cart yêu cầu `CUSTOMER` qua method security.


## V5 — Ordering / atomic checkout

Ordering giờ là module thật. Checkout là một transaction xuyên public contract của Identity, Cart, Catalog và Inventory.

```text
CUSTOMER JWT
   ↓ IdentityContext
ACTIVE Cart
   ↓ Catalog revalidate
Inventory.reserve(all lines)
   ↓
Order(PENDING_CONFIRMATION)
   ↓
Cart CHECKED_OUT
   ↓
COMMIT
```

Nếu bất kỳ bước nào fail thì transaction rollback toàn bộ. Order giữ snapshot giao dịch độc lập với Catalog.
`confirm` (MERCHANT/ADMIN) gọi Inventory.commit; `cancel` gọi Inventory.release.

## V6 — Domain events + persistent publication registry

V6 tách **secondary side-effect** khỏi Ordering mà không phá các invariant stock/order.

```text
                         ┌────────────────────────────┐
                         │       Ordering TX A        │
                         │                            │
Cart/Catalog/Inventory ─▶│ core state + Order         │
                         │ publish business event     │
                         └─────────────┬──────────────┘
                                       │ same transaction
                                       ▼
                         ┌────────────────────────────┐
                         │     event_publication      │
                         │ Spring Modulith JDBC       │
                         └─────────────┬──────────────┘
                                       │ AFTER COMMIT / async
                                       ▼
                         ┌────────────────────────────┐
                         │ Notification TX B          │
                         │ @ApplicationModuleListener │
                         └─────────────┬──────────────┘
                                       ▼
                         notification_intents
```

### Core invariant vẫn synchronous

Không event hóa:

```text
reserve / commit / release inventory
```

vì order và stock phải commit/rollback cùng nhau.

### Public event surface

```text
ordering::events
├── OrderPlaced
├── OrderConfirmed
└── OrderCancelled
```

Notification chỉ được phụ thuộc named interface đó.

### Delivery semantics

- publication được persist trong transaction producer;
- listener chạy async sau commit;
- listener dùng transaction riêng;
- consumer phải idempotent vì retry/resubmit có thể giao cùng event lại;
- V6 dùng `eventId` + database UNIQUE + `ON CONFLICT DO NOTHING`.

Xem chi tiết ở `docs/events.md` và ADR-0006.

## V7 — RabbitMQ externalization

V7 thêm asynchronous integration boundary **sau** domain event V6.

```text
Ordering TX
   │
   ├─ core invariant: Cart / Inventory / Order
   │
   └─ publish domain event
          │
          ├─ Notification local listener
          │
          └─ persistent publication -> AMQP externalizer -> RabbitMQ
```

Producer exchange:

```text
relic.ordering.events.v1
```

Domain event được map sang versioned wire message V1 trước khi publish. Vì vậy refactor internal event không mặc định đồng nghĩa breaking public contract.

Local profile declare thêm seminar observer queue để có thể nhìn payload trực tiếp trong RabbitMQ Management UI. Queue này không được coi là production consumer architecture.

Chi tiết failure semantics, idempotency, routing và demo xem `docs/rabbitmq.md`.


## V8 — Redis Catalog read cache

V8 cache đúng read path đã tồn tại thay vì cache business state một cách tùy tiện.

```text
GET /api/v1/products*
GET /api/v1/collections
        ↓
Spring Cache proxy
   ┌────┴────┐
   │         │
 Redis HIT   MISS
             ↓
      CatalogQueryService
             ↓
         PostgreSQL
```

Cache namespaces:

```text
catalog-search-v1       TTL 45s
catalog-product-v1      TTL 2m
catalog-collections-v1  TTL 10m
```

### Correctness boundary

`CatalogProducts` **không được cache ở V8**. Cart/Ordering dùng contract này cho sellable snapshot/revalidation và phải nhìn source of truth.

```text
UI read path             Transaction verification path
CatalogQueryService      CatalogProducts
      │ cache                  │ no cache
      ▼                        ▼
    Redis                  PostgreSQL
```

Vì vậy stale UI cache trong TTL không làm checkout âm thầm chấp nhận stale price/status.

### Failure boundary

Redis dùng fail-open cache error policy: lỗi GET/PUT cache được log rồi request rơi về PostgreSQL.
Redis không có persistence/volume ở local Compose để nhấn mạnh cache là derived state.

Test suite bình thường dùng `spring.cache.type=none`; chỉ `CatalogRedisCacheIntegrationTest` bật Redis thật bằng Testcontainers.

Chi tiết key canonicalization, TTL, JSON serialization và invalidation roadmap xem `docs/cache.md` + ADR-0008.
