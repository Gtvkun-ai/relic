# RELIC V6 — Event Model & Operations Guide

## 1. Event nào đang tồn tại?

| Event | Producer | Khi nào phát | Consumer V6 |
|---|---|---|---|
| `OrderPlaced` | Ordering | checkout core state đã thành công, trước commit | Notification |
| `OrderConfirmed` | Ordering | order confirm + inventory commit đã thành công, trước commit | Notification |
| `OrderCancelled` | Ordering | cancel + inventory release đã thành công, trước commit | Notification |

## 2. Event nào KHÔNG tồn tại?

V6 không phát các event kiểu command trá hình:

```text
SendOrderEmail
DecreaseStock
ReleaseInventory
CreateNotification
```

Tên đó nói module khác phải làm gì, làm producer biết quá nhiều về consumer.

RELIC dùng fact:

```text
OrderPlaced
OrderConfirmed
OrderCancelled
```

Consumer tự quyết định reaction.

## 3. Transaction timeline

```text
Request thread
│
├─ BEGIN TX A
│
├─ Ordering changes core state
│
├─ publish OrderPlaced
│     └─ registry INSERT event_publication
│
├─ COMMIT TX A
│
└─ HTTP response

Async listener thread
│
├─ AFTER COMMIT receives OrderPlaced
├─ BEGIN TX B (REQUIRES_NEW)
├─ INSERT notification_intents ON CONFLICT DO NOTHING
├─ COMMIT TX B
└─ registry -> COMPLETED
```

## 4. Đọc registry trong PostgreSQL

### Publication gần nhất

```sql
select
    id,
    listener_id,
    event_type,
    publication_date,
    completion_date,
    status,
    completion_attempts,
    last_resubmission_date
from event_publication
order by publication_date desc;
```

### Event chưa hoàn tất

```sql
select *
from event_publication
where status is distinct from 'COMPLETED'
order by publication_date;
```

### Notification intent

```sql
select *
from notification_intents
order by created_at desc;
```

## 5. Hiểu status

Spring Modulith 2.x có lifecycle publication như:

```text
PUBLISHED
PROCESSING
COMPLETED
FAILED
RESUBMITTED
```

V6 không viết SQL để tự sửa status. Registry sở hữu lifecycle này.

## 6. Vì sao không bật auto-republish-on-restart ngay?

Tự retry khi boot nghe tiện nhưng có hai rủi ro nếu team chưa chuẩn hóa consumer:

1. listener cũ không idempotent -> duplicate side-effect;
2. deployment vừa lên có thể bị burst retry lớn.

V6 ưu tiên quan sát và chứng minh idempotency trước.

Sau này có thể thêm policy retry có metric/alert, hoặc dùng API resubmission của Spring Modulith.

## 7. Rule khi thêm event mới

Mỗi event mới phải trả lời được:

1. Đây là **fact đã xảy ra** hay command trá hình?
2. Core transaction có thể commit nếu consumer fail không?
3. Payload có leak JPA entity/internal class không?
4. Có `eventId`/idempotency key chưa?
5. Consumer retry có tạo duplicate side-effect không?
6. Listener id có ổn định/version rõ không?
7. Có integration test cho rollback + duplicate delivery chưa?

Nếu câu 2 là **không**, nhiều khả năng hành vi đó phải ở transaction đồng bộ thay vì async event.

## 8. Rule khi sửa event schema

Không xóa/đổi nghĩa field một cách im lặng khi event đã có external consumer.

Trước V7, event mới chỉ nội bộ nên migration nhẹ hơn. Sau khi externalize RabbitMQ, event payload trở thành integration contract thật.

Khuyến nghị sau V7:

```text
OrderPlacedV1
OrderPlacedV2
```

hoặc schema-version strategy rõ ràng nếu breaking change.

## 9. V7 hand-off

RabbitMQ không nên thay domain event bằng một model message hoàn toàn khác nếu không cần thiết.

Flow dự kiến:

```text
OrderPlaced
   ├─ local Notification listener
   └─ Spring Modulith externalization -> AMQP/RabbitMQ
```

Producer vẫn chỉ hiểu business fact; broker là infrastructure concern.
