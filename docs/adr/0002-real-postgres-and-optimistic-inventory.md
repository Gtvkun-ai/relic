# ADR-0002 — Real PostgreSQL integration tests và optimistic inventory

- Status: Accepted
- Version: RELIC V2

## Context

V1 có Catalog nhưng repository/service test chủ yếu dùng mock. Điều đó không chứng minh:

- Flyway migration chạy được từ database sạch;
- Hibernate mapping khớp PostgreSQL;
- JPQL query thực thi đúng trên PostgreSQL;
- concurrency của stock an toàn khi có nhiều transaction thật.

RELIC bán collectible/limited edition nên oversell là lỗi nghiệp vụ cốt lõi, không phải edge case.

## Decision 1 — Testcontainers PostgreSQL

Integration test backend dùng `postgres:17-alpine` qua Testcontainers + Spring Boot `@ServiceConnection`.

Không dùng H2 làm database thay thế vì mục tiêu của suite là kiểm tra đúng PostgreSQL semantics/migration.

`@ApplicationModuleTest` được dùng để bootstrap theo module thay vì mặc định bật toàn bộ application.

## Decision 2 — Inventory tách khỏi Catalog entity

Catalog expose `CatalogProducts` ở package gốc. Inventory chỉ dùng contract này để kiểm tra product active và edition limit.

Không expose `Product` entity hoặc `ProductRepository` ra ngoài Catalog.

## Decision 3 — Optimistic locking

`inventory_items` có cột `version`; entity dùng JPA `@Version`.

Lý do:

- contention dự kiến thấp/trung bình;
- không giữ database row lock trong thời gian user suy nghĩ/checkout;
- phát hiện lost update rõ ràng;
- phù hợp với reservation flow sẽ được xây ở phase sau.

V2 không retry mù optimistic-lock conflict. Caller nhận `CONCURRENT_UPDATE` và phải reload/retry use case có kiểm soát. Với stock cuối cùng, một caller cũng có thể nhận `INSUFFICIENT_STOCK` nếu transaction kia commit trước lúc nó đọc.

## Decision 4 — Invariant ở cả domain và database

Domain kiểm tra quantity/available/reserved. PostgreSQL tiếp tục enforce:

```text
on_hand >= 0
reserved >= 0
reserved <= on_hand
version >= 0
```

Hai lớp bảo vệ giải quyết hai failure mode khác nhau: domain cho lỗi có nghĩa; DB constraint là hàng rào cuối cùng trước dữ liệu sai.

## Consequences

### Positive

- `mvn test` integration suite tự dựng database sạch nếu Docker khả dụng.
- Migration drift được phát hiện sớm.
- Concurrency có test thật thay vì mock.
- Inventory có boundary đủ sạch để Cart/Ordering phát triển tiếp.

### Cost

- Integration test cần Docker/Podman và chậm hơn unit test.
- V2 mới có reservation counters, chưa có reservation token/expiry.
- `product_id` chưa có cross-module FK; hard-delete Product cần được cấm/kiểm soát ở Catalog.

## Follow-up

- V3 Identity/RBAC.
- Sau Cart: thêm `InventoryReservation` có owner, expiry và idempotency.
- Sau Ordering: event-driven reserve/commit/release và test transaction boundary.
