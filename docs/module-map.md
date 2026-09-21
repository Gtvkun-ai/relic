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

## Hướng tổng thể (Ordering đã implement ở V5; Notification event consumer ở V6; Payment còn dự kiến)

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

Payment vẫn là **hướng dự kiến**. Ordering và Notification đã là module thật; `Notification -> ordering::events` là dependency event contract một chiều. `ModularArchitectureTest` là nguồn sự thật cuối cùng.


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

Cart đã phụ thuộc `identity` public API ở V4; Ordering sẽ làm tương tự ở phase sau. Cả hai không được import `identity.domain.UserAccount` hay repository.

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
