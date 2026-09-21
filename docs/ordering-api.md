# RELIC V5 — Ordering / Checkout API

## Checkout

```http
POST /api/v1/orders/checkout
Authorization: Bearer <customer-token>
```

Flow trong **một transaction PostgreSQL**:

```text
IdentityContext -> active Cart
      ↓
Catalog revalidate price/currency/ACTIVE
      ↓
Inventory.reserve từng line
      ↓
Order(PENDING_CONFIRMATION) + transaction snapshot
      ↓
Cart -> CHECKED_OUT
      ↓
COMMIT
```

Nếu bất kỳ line nào hết stock, toàn transaction rollback: reservation trước đó, order và cart status đều không bị để lại nửa chừng.

### Price revalidation

Cart lưu snapshot để render UI nhưng không khóa giá. Nếu Catalog thay đổi giá/currency sau khi item vào cart, checkout trả:

```text
409 ORDER_PRICE_CHANGED
```

RELIC không âm thầm charge giá mới. Client phải refresh cart/cho user nhìn thấy giá mới rồi checkout lại.

## Đọc order của chính customer

```http
GET /api/v1/orders
GET /api/v1/orders/{orderId}
Authorization: Bearer <customer-token>
```

Một CUSTOMER khác hỏi order ID không thuộc mình sẽ nhận `404`, không phải `403`, để tránh lộ sự tồn tại của order.

## Cancel pending order

```http
POST /api/v1/orders/{orderId}/cancel
```

- CUSTOMER: chỉ order của chính mình.
- MERCHANT/ADMIN: được thao tác order bất kỳ.
- Chỉ `PENDING_CONFIRMATION` mới cancel được.
- Cancel gọi `Inventory.release` trong cùng transaction.

## Confirm order

```http
POST /api/v1/orders/{orderId}/confirm
Authorization: Bearer <merchant-or-admin-token>
```

V5 chưa tích hợp payment provider thật. Endpoint này đại diện cho downstream confirmation và bị khóa `MERCHANT/ADMIN`.

Transition:

```text
PENDING_CONFIRMATION
        │
        ├── confirm -> CONFIRMED -> Inventory.commit
        │
        └── cancel  -> CANCELLED -> Inventory.release
```

CUSTOMER không được tự confirm giao dịch.
