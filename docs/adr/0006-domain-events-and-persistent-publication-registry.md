# ADR-0006 — Domain Events + Persistent Event Publication Registry

- **Status:** Accepted
- **Version:** RELIC V6
- **Date:** 2026-09-21

## 1. Context

V5 đã có flow commerce cốt lõi:

```text
Cart -> Catalog revalidation -> Inventory reserve -> Order -> Cart CHECKED_OUT
```

và các transition:

```text
PENDING_CONFIRMATION -> CONFIRMED -> Inventory.commit
PENDING_CONFIRMATION -> CANCELLED -> Inventory.release
```

Nếu tiếp tục thêm Notification/Analytics bằng cách gọi service trực tiếp trong `OrderingService`, dependency graph sẽ dần thành:

```text
Ordering
 ├─ Cart
 ├─ Catalog
 ├─ Inventory
 ├─ Notification
 ├─ Analytics
 ├─ Email
 └─ RabbitMQ
```

Đó là coupling sai hướng. Một order hợp lệ không nên thất bại chỉ vì email server lỗi hoặc Notification code throw exception.

## 2. Decision

RELIC V6 dùng **domain/application events nội bộ** cho side-effect thứ cấp và dùng **Spring Modulith JDBC Event Publication Registry** để làm publication bền.

Ordering phát ba business fact công khai:

```text
OrderPlaced
OrderConfirmed
OrderCancelled
```

Các event nằm trong named interface:

```text
ordering::events
```

Notification được phép phụ thuộc đúng named interface này:

```text
allowedDependencies = ordering::events
```

Notification KHÔNG được import:

```text
ordering.application.*
ordering.domain.*
ordering.infrastructure.*
```

## 3. Điều KHÔNG chuyển sang async

V6 cố ý KHÔNG event hóa các invariant bắt buộc nhất quán ngay lập tức:

```text
checkout -> Inventory.reserve
confirm  -> Inventory.commit
cancel   -> Inventory.release
```

Các thao tác đó vẫn chạy đồng bộ trong transaction cốt lõi.

Lý do: nếu `OrderConfirmed` được commit trước rồi Inventory listener thất bại, hệ thống có thể rơi vào trạng thái:

```text
order = CONFIRMED
stock = vẫn reserved
```

Đó không phải eventual consistency chấp nhận được ở phase hiện tại; đó là phá invariant.

Rule được chốt:

> **Core invariant = synchronous transaction. Secondary reaction = domain event.**

## 4. Vì sao ApplicationEventPublisher vẫn ổn?

`ApplicationEventPublisher` chỉ là cơ chế phát event in-process. Độ bền không đến từ publisher mà đến từ Spring Modulith Event Publication Registry.

Flow thật:

```text
TX A: Ordering
  1. update business state
  2. publish OrderPlaced
  3. Event Publication Registry ghi event_publication
  4. COMMIT

sau COMMIT:
  5. Notification @ApplicationModuleListener chạy async
  6. TX B: ghi notification_intents
  7. listener thành công
  8. registry mark COMPLETED
```

Điểm quan trọng là bước 3 nằm trong **cùng transaction** với business state.

Nếu TX A rollback:

```text
orders rollback
inventory rollback
event_publication rollback
```

Nếu TX A commit nhưng process chết trước khi listener xử lý xong, publication vẫn tồn tại trong DB để retry/resubmit sau này.

## 5. Vì sao JDBC registry?

Business persistence của RELIC dùng JPA, nhưng event registry dùng JDBC starter.

Lý do:

1. `event_publication` là hạ tầng tích hợp, không phải domain entity.
2. JDBC vẫn dùng cùng `DataSource`/transaction manager nên publication atomic với business transaction.
3. Không cần đưa entity kỹ thuật của Spring Modulith vào persistence model của RELIC.
4. Dễ nhìn trực tiếp lifecycle publication trong PostgreSQL khi học/debug.

## 6. Schema ownership

Flyway tiếp tục là nguồn sự thật duy nhất của schema.

V6 tạo:

```text
event_publication
notification_intents
```

và cấu hình:

```text
spring.modulith.events.jdbc.schema-initialization.enabled=false
```

Không cho Spring Modulith tự âm thầm tạo bảng.

## 7. Completion mode

V6 dùng:

```text
spring.modulith.events.completion-mode=UPDATE
```

Publication hoàn tất vẫn ở DB với:

```text
status = COMPLETED
completion_date != null
```

Ưu điểm giai đoạn học/debug:

- nhìn được event nào đã chạy;
- thấy listener id;
- thấy số completion attempts;
- thấy publication/complete timestamp.

Trade-off:

- bảng sẽ tăng theo thời gian;
- production cần purge/archive policy.

V6 chưa thêm scheduler purge để tránh tự động xóa bằng chứng trước khi team hiểu registry. Có thể thêm ở phase vận hành sau.

## 8. Listener semantics

Notification dùng `@ApplicationModuleListener`.

Semantics mong muốn:

```text
@Async
@TransactionalEventListener(AFTER_COMMIT)
@Transactional(REQUIRES_NEW)
```

Nghĩa là:

- request transaction không chờ side-effect để commit;
- listener có transaction riêng;
- listener fail không rollback order đã commit;
- registry giữ publication để retry.

## 9. Stable listener ID

Listener dùng ID cố định:

```text
notification.order-placed.v1
notification.order-confirmed.v1
notification.order-cancelled.v1
```

Không dựa vào default `package.Class.method()`.

Lý do: listener identifier được persist trong registry. Rename/refactor code không nên vô tình đổi identity của integration consumer.

Chỉ tăng `v2` khi semantics consumer thay đổi đủ lớn để coi là consumer contract mới.

## 10. Idempotency

Retry/resubmit tạo mô hình giao hàng gần với **at-least-once**, vì vậy side-effect phải idempotent.

Mỗi event có:

```text
eventId UUID
```

Notification lưu:

```text
UNIQUE(source_event_id, notification_type)
```

và insert bằng PostgreSQL:

```sql
ON CONFLICT DO NOTHING
```

Do đó cùng event được deliver nhiều lần vẫn chỉ tạo một notification intent.

Không tuyên bố "exactly once". RELIC thiết kế consumer chịu duplicate thay vì dựa vào giả định delivery hoàn hảo.

## 11. Event payload design

Event là immutable Java record và chứa fact tối thiểu cần thiết.

`OrderPlaced` chứa:

```text
eventId
orderId
ownerId
sourceCartId
subtotal
currency
itemCount
occurredAt
```

Notification không cần gọi lại Ordering để lấy các field cơ bản này.

Không nhét JPA entity vào event vì:

- entity có lazy proxy;
- serialization phụ thuộc persistence model;
- thay đổi entity dễ phá integration contract;
- consumer vô tình coupling vào internals của producer.

## 12. Notification intent không phải event store

`notification_intents` là projection/side-effect state của Notification.

Nó không thay thế `event_publication`:

```text
event_publication     = hạ tầng delivery/retry
notification_intents  = state do Notification sở hữu
```

V6 chưa gửi email thật. Intent `PENDING` là điểm nối sạch cho phase notification delivery sau này.

## 13. Test strategy

V6 integration test dùng PostgreSQL Testcontainers và kiểm tra:

1. checkout thật tạo `OrderPlaced`;
2. registry có publication;
3. async listener tạo notification intent;
4. publication cuối cùng `COMPLETED`;
5. confirm phát `OrderConfirmed` độc lập;
6. checkout fail không publish `OrderPlaced`;
7. cùng event bị publish hai lần vẫn chỉ tạo một intent.

Test cố ý polling có timeout vì listener async. Không dùng fixed sleep làm assertion chính.

## 14. Consequences

### Positive

- Ordering không phụ thuộc Notification.
- Secondary failure không rollback core transaction.
- Publication bền qua database.
- Có nền retry/resubmit.
- V7 RabbitMQ có thể externalize chính các event hiện tại.
- Consumer có idempotency contract rõ ràng.

### Negative / trade-offs

- Eventual consistency xuất hiện ở side-effect.
- Debug cần hiểu hai transaction khác nhau.
- `event_publication` cần housekeeping về sau.
- Event schema trở thành contract, phải version cẩn thận.
- Async test phức tạp hơn synchronous unit test.

## 15. Future

V7 có thể thêm RabbitMQ bằng cách externalize selected ordering events.

Mục tiêu là:

```text
Ordering transaction
  -> domain event
  -> persistent publication
  -> local Notification listener
  -> RabbitMQ externalization
```

không đổi logic checkout/confirm/cancel.
