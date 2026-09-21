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

## Hướng dự kiến khi các module còn lại được implement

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

Mũi tên ngoài `Inventory -> Catalog` vẫn chỉ là **hướng dự kiến**. Khi code thật xuất hiện, `ModularArchitectureTest` là nguồn sự thật cuối cùng.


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

Cart/Ordering được phép phụ thuộc `identity` public API ở phase sau; không được import `identity.domain.UserAccount` hay repository.
