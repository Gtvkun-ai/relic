# RELIC Module Map

## Dependency hiện tại

```text
┌──────────────┐
│   Catalog    │
│              │
│ public API:  │
│ CatalogProducts
└──────▲───────┘
       │ allowed dependency
       │
┌──────┴───────┐
│  Inventory   │
│ @Version     │
│ reserve      │
│ release      │
│ commit       │
└──────────────┘
```

Inventory **không** import:

```text
catalog.domain.Product
catalog.infrastructure.ProductRepository
```

Nó chỉ nhìn thấy:

```text
catalog.CatalogProducts
catalog.CatalogProducts.ProductReference
```

## Dependency graph của các module nghiệp vụ

```text
                     ┌──────────────┐
                     │   Identity   │
                     └──────┬───────┘
                            │ auth context
                            ▼
┌──────────────┐      ┌──────────────┐      ┌──────────────┐
│   Catalog    │─────▶│     Cart     │─────▶│   Ordering   │
└──────┬───────┘      └──────────────┘      └──────┬───────┘
       │                                           │
       │ public product reference                  ├──────────▶ Payment
       ▼                                           │
┌──────────────┐                                   ├──────────▶ Notification
│  Inventory   │◀──────────────────────────────────┘
└──────────────┘          reserve/commit/event
```

Payment hiện là module thật, xử lý VNPay và đối soát; Notification tiêu thụ event nghiệp vụ để tạo intent gửi email. `Notification -> ordering::events` là dependency event contract một chiều. Analytics và Reporting bổ sung luồng đọc/quan sát; `ModularArchitectureTest` là nguồn kiểm tra dependency cuối cùng.


## V3 identity public surface

```text
identity
├── public: IdentityContext
│   └── Actor(userId, email, roles)
└── internal
    ├── api
    ├── application
    ├── domain
    └── infrastructure
```

Cart phụ thuộc `identity` public API từ V4; Ordering cũng dùng cùng public contract từ V5. Cả hai không được import `identity.domain.UserAccount` hay repository.

## V4 — Cart dependency thật

```text
┌──────────────┐          ┌──────────────┐
│   Identity   │          │   Catalog    │
│ public:      │          │ public:      │
│ IdentityCtx  │          │ CatalogProducts
└──────┬───────┘          └──────┬───────┘
       │ ownerId                  │ sellable snapshot
       └────────────┬─────────────┘
                    ▼
             ┌──────────────┐
             │     Cart     │
             │ owner-scoped │
             │ @Version     │
             └──────────────┘
```

`Cart` khai báo:

```text
allowedDependencies = identity, catalog
```

Nó không import `UserAccount`, `Product`, repository nội bộ hay Inventory repository.
Cart cũng chưa gọi Inventory vì add-to-cart không phải stock reservation.


## V5 — Ordering dependency thật

```text
IdentityContext ───────┐
CartOperations ────────┤
CatalogProducts ───────┼──> Ordering
InventoryOperations ───┘       │
                               ├─ reserve -> PENDING_CONFIRMATION
                               ├─ confirm -> commit stock
                               └─ cancel  -> release stock
```

Ordering khai báo `allowedDependencies = identity, cart, catalog, inventory` và chỉ dùng public contract ở package gốc.
`orders.source_cart_id` unique + `Cart.@Version` + `InventoryItem.@Version` tạo hàng rào chống double checkout/oversell.

## V6 — Event dependency thật

```text
┌──────────────────┐
│     Ordering     │
│                  │
│ internal state   │
│ + publish event  │
└────────┬─────────┘
         │
         │ public named interface: ordering::events
         ▼
┌──────────────────────────────┐
│ OrderPlaced                  │
│ OrderConfirmed               │
│ OrderCancelled               │
└──────────────┬───────────────┘
               │ event dependency only
               ▼
┌──────────────────┐
│   Notification   │
│ ApplicationModule│
│ Listener         │
└──────────────────┘
```

`Notification` khai báo:

```text
allowedDependencies = ordering::events
```

Nó không có quyền import `OrderingService`, `Order`, `OrderRepository`.

### Dependency graph sau V6

```text
Identity ───────────────┐
Catalog ────────┐       │
                ▼       ▼
              Cart ──▶ Ordering ──(event)──▶ Notification
                │       ▲
Catalog ──▶ Inventory ──┘
```

Mũi tên `Ordering -> Notification` ở đây **không phải Java dependency trực tiếp**. Ordering không biết Notification tồn tại;
Notification là bên phụ thuộc vào public event contract của Ordering.

## V7 — External integration edge

V7 không tạo Java dependency từ Ordering sang RabbitMQ.

```text
                    internal contract
Ordering  ───────────────────────────────▶ Notification
   │
   │ publish OrderPlaced/Confirmed/Cancelled
   ▼
Spring Modulith Event Publication Registry
   │
   │ integration adapter (config layer)
   ▼
RabbitMQ exchange: relic.ordering.events.v1
   │
   ├── order.placed.v1
   ├── order.confirmed.v1
   └── order.cancelled.v1
```

Wire payload nằm ở `com.relic.integration.amqp.ordering`, không nằm trong domain aggregate.

`ModularArchitectureTest` vẫn chỉ thấy business dependency graph cũ; RabbitMQ là infrastructure edge, không phải business module mới.


## V8 — Cache edge không phải business-module dependency

Redis không được thêm thành một ApplicationModule. Nó là infrastructure backing store cho Catalog read model.

```text
                     public HTTP read
                           │
                           ▼
                    CatalogQueryService
                      │            │
                 cache HIT       cache MISS
                      │            │
                      ▼            ▼
                    Redis      PostgreSQL

Cart / Ordering ──▶ CatalogProducts ──▶ PostgreSQL
                         (không cache)
```

Điều này giữ business graph của Spring Modulith không đổi: Redis là technical edge bên trong Catalog, tương tự RabbitMQ externalizer là technical edge bên ngoài Ordering event contract.

## V13 — JasperReports

- `reporting` là module kỹ thuật thuần, không truy vấn DB; `catalog` và `ordering` được phép dùng public class `ReportPdf`.
- Ordering chỉ đọc `orders`, `order_items`; metadata Drop/certificate qua `catalog.DropReportCatalog`, không import repository nội bộ Catalog.
- Certificate PDF chỉ tải bởi CUSTOMER đúng chủ sở hữu, báo cáo toàn hệ thống chỉ ADMIN. REST và broker V12 không đổi.
- Mẫu JRXML trong `backend/src/main/resources/reports/`. Quy trình chạy chung nằm trong `QUICKSTART.md`; mô tả kiến trúc ở `docs/architecture.md`.

## V14 — GraphQL quản trị

GraphQL nằm trong Catalog, chỉ đọc. REST vẫn xử lý checkout, VNPay và thao tác ghi. Ranh giới module được mô tả trong `docs/architecture.md`.

## V15 — Kafka Analytics

- Module `analytics` chỉ phụ thuộc `catalog` (batch metadata ACTIVE), `identity` (actor) và `ordering::events` (`ConfirmedProductUnits`).
- Ordering phát event trong transaction xác nhận; `ConfirmedUnitsListener` ghi `analytics_outbox` ngay trong transaction, không gọi Kafka.
- Publisher gửi topic `relic.analytics.v1`, key productId. Consumer group `relic-analytics-v1` ghi `analytics_events` trước khi commit offset. Primary key chống đếm trùng.
- Dashboard đọc event log thuộc Analytics, không truy vấn bảng Orders hay Catalog trực tiếp. RabbitMQ vẫn xử lý Notice/Email riêng biệt.
- Kafka local và các profile ứng dụng được cấu hình trong `infra/docker-compose.yml`; luồng chạy cơ bản nằm trong `QUICKSTART.md`.
