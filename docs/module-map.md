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

## Hướng tổng thể (Cart đã implement ở V4; Ordering/Payment/Notification còn dự kiến)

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

Các mũi tên sang Ordering/Payment/Notification vẫn là **hướng dự kiến**. `Inventory -> Catalog` và `Cart -> Identity/Catalog` đã là dependency thật; `ModularArchitectureTest` là nguồn sự thật cuối cùng.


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
