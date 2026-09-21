# RELIC Module Map

```text
                     ┌──────────────┐
                     │   Identity   │
                     └──────┬───────┘
                            │ auth context (future)
                            ▼
┌──────────────┐      ┌──────────────┐      ┌──────────────┐
│   Catalog    │─────▶│     Cart     │─────▶│   Ordering   │
└──────────────┘      └──────────────┘      └──────┬───────┘
       │                                           │
       │ product identity                          ├──────────▶ Payment
       ▼                                           │
┌──────────────┐                                   ├──────────▶ Notification
│  Inventory   │◀──────────────────────────────────┘
└──────────────┘          reservation/commit
```

Các mũi tên trên là **hướng dự kiến**, không phải dependency đã được implement. Khi code thật xuất hiện, architecture test mới là nguồn sự thật cuối cùng.
