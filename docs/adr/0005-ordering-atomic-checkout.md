# ADR 0005 — Atomic checkout, transaction snapshot và order state machine

## Trạng thái
Accepted — V5.

## Bối cảnh

V4 có Cart nhưng cart chỉ là ý định mua. V2 Inventory đã có `reserve/release/commit` + optimistic locking. V5 cần nối Identity, Cart, Catalog và Inventory thành flow giao dịch mà không phá module boundary.

## Quyết định 1 — Ordering là orchestrator

Ordering phụ thuộc đúng public contract:

```text
IdentityContext
CartOperations
CatalogProducts
InventoryOperations
```

Nó không import `CartRepository`, `Product`, `InventoryItemRepository` hay entity implementation module khác.

## Quyết định 2 — Checkout là một transaction

RELIC hiện là modular monolith, các module dùng chung PostgreSQL và transaction manager. Vì vậy checkout dùng một transaction xuyên các public service contract:

1. lấy active cart theo actor;
2. revalidate Catalog;
3. reserve tất cả stock;
4. persist order snapshot;
5. đánh dấu cart CHECKED_OUT;
6. commit.

Failure ở bất kỳ bước nào rollback toàn bộ. Đây là lợi thế hiện tại của modular monolith; chưa cần distributed saga khi chưa có microservice.

## Quyết định 3 — Không âm thầm đổi giá

Cart price là UI snapshot. Ordering đọc Catalog lần cuối khi checkout.
Nếu price/currency khác snapshot trong Cart, checkout fail `PRICE_CHANGED`; user phải refresh và xác nhận giá mới.

## Quyết định 4 — Order snapshot độc lập

`order_items` giữ slug/name/unitPrice/currency/quantity tại thời điểm giao dịch. Sau này Catalog đổi tên hoặc giá, lịch sử order vẫn giữ nguyên dữ liệu giao dịch.

## Quyết định 5 — State machine tối thiểu

```text
PENDING_CONFIRMATION -> CONFIRMED
PENDING_CONFIRMATION -> CANCELLED
```

- Checkout reserve stock và tạo `PENDING_CONFIRMATION`.
- Confirm commit reservation thành sale thật.
- Cancel release reservation.
- Terminal state không chuyển lần hai.

V5 chưa có payment provider thật. Confirmation HTTP endpoint chỉ là adapter tạm cho MERCHANT/ADMIN; Payment module sau này nên gọi application/public contract thay vì sửa DB trực tiếp.

## Concurrency / double checkout

- Cart dùng `@Version`.
- Order dùng `@Version`.
- `orders.source_cart_id` là `UNIQUE`.
- Inventory dùng `@Version`.

Hai checkout cùng một cart không thể tạo hai order hợp lệ: transaction thua sẽ gặp optimistic lock hoặc unique conflict và rollback reservation/order của chính nó.

## Giới hạn có chủ đích của V5

Inventory hiện vẫn dùng **reservation counter**, chưa có reservation row/token/TTL riêng cho từng order.
State machine của Order giữ quantity cần release/commit nên checkout/confirm/cancel vẫn nhất quán trong modular monolith,
nhưng reservation tự hết hạn chưa được giải quyết. Phase sau có thể thêm expiry worker hoặc reservation identity khi có yêu cầu timeout thật.
