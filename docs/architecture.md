# RELIC Architecture Baseline

## 1. Kiến trúc hiện tại

RELIC dùng **modular monolith**: một Spring Boot application, một PostgreSQL database và một deployment unit, nhưng domain được chia theo business capability.

```text
com.relic
├── catalog        # đã có vertical slice thật
├── identity       # boundary đã khai báo, chưa implement
├── inventory      # boundary đã khai báo, chưa implement
├── cart           # boundary đã khai báo, chưa implement
├── ordering       # boundary đã khai báo, chưa implement
├── payment        # boundary đã khai báo, chưa implement
└── notification   # boundary đã khai báo, chưa implement
```

Spring Modulith chạy ở chế độ `explicitly-annotated`, vì vậy chỉ package có `@ApplicationModule` mới được xem là business module. Các package kỹ thuật như `config` và health endpoint không làm nhiễu module graph.

## 2. Quy tắc module

Mỗi module khi bắt đầu có code nên đi theo cấu trúc tối thiểu:

```text
<module>/
├── api/             # HTTP adapter (vẫn là internal package theo Spring Modulith)
├── application/     # use case / orchestration
├── domain/          # entity, value object, business invariant
└── infrastructure/  # JPA repository, adapter kỹ thuật
```

Đây là guideline, không phải luật phải tạo đủ bốn folder dù module chưa cần. Không tạo abstraction chỉ để "đẹp kiến trúc". Nếu module cần API cho **module khác gọi**, đặt contract ở package gốc của module hoặc khai báo `@NamedInterface`; đừng mặc định coi subpackage `api` là public chỉ vì tên của nó.

### Boundary quan trọng

- `catalog`: mô tả thứ đang bán; không sở hữu stock.
- `inventory`: stock, reservation, chống oversell.
- `cart`: ý định mua tạm thời của customer.
- `ordering`: snapshot giao dịch và vòng đời order.
- `payment`: adapter/payment state, không điều khiển order bằng cách sửa DB trực tiếp.
- `notification`: side effect sau nghiệp vụ, ưu tiên event khi triển khai.

## 3. Database ownership

Hiện vẫn dùng một PostgreSQL schema vật lý. Ownership là **logic theo module**, chưa tách database.

- Flyway là nguồn sự thật của schema.
- Hibernate dùng `ddl-auto=validate`, không tự tạo/sửa bảng.
- Migration chỉ chứa schema/reference data thật sự ổn định.
- Demo data local được seed bằng component `@Profile("local")`, không nhét vào migration production.

## 4. Catalog vertical slice V1

Luồng đọc hiện tại:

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

## 5. Hàng rào kiến trúc

`ModularArchitectureTest` gọi `ApplicationModules.verify()`.

Build sẽ fail khi module graph có cycle hoặc code truy cập internal package của module khác trái quy tắc Spring Modulith. Khi bắt đầu có dependency thật giữa các module, bổ sung `allowedDependencies` vào `@ApplicationModule` để siết chặt thêm.

## 6. Thứ tự triển khai tiếp

1. Identity + JWT/RBAC.
2. Inventory + optimistic locking/reservation.
3. Cart.
4. Ordering + state transitions.
5. Domain event nội bộ giữa Ordering / Inventory / Notification.
6. Redis chỉ khi có cache use-case rõ.
7. RabbitMQ chỉ khi cần externalize async work/event.

Không tách microservice trước khi modular monolith đã có boundary và luồng nghiệp vụ đủ trưởng thành.
