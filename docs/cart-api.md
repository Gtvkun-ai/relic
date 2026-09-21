# RELIC V4 — Cart API

Tất cả endpoint cần:

```http
Authorization: Bearer <customer-access-token>
```

Owner không xuất hiện trong request; backend lấy owner từ JWT thông qua `IdentityContext`.

## Đọc cart hiện tại

```http
GET /api/v1/cart
```

Nếu user chưa có cart, response là read-model rỗng (`cartId = null`, `items = []`). GET không tự tạo row trong database.

## Thêm item

```http
POST /api/v1/cart/items
Content-Type: application/json

{
  "productId": "<uuid>",
  "quantity": 2
}
```

Nếu product đã có trong cart, quantity được cộng dồn. Tổng quantity cho một product giới hạn `1..99`.

## Đặt quantity tuyệt đối

```http
PUT /api/v1/cart/items/<productId>
Content-Type: application/json

{
  "quantity": 3
}
```

Thao tác này hỏi Catalog lại và refresh snapshot tên/giá/currency hiện tại.

## Xóa một item

```http
DELETE /api/v1/cart/items/<productId>
```

## Xóa toàn bộ item

```http
DELETE /api/v1/cart
```

Cart row vẫn tồn tại để giữ identity/version; chỉ item bị xóa.

## Response shape

```json
{
  "cartId": "<uuid>",
  "version": 2,
  "items": [
    {
      "productId": "<uuid>",
      "slug": "obsidian-relay",
      "name": "Obsidian Relay",
      "unitPrice": 1290000.00,
      "currency": "VND",
      "quantity": 2,
      "lineTotal": 2580000.00
    }
  ],
  "totalQuantity": 2,
  "totals": [
    {"currency": "VND", "amount": 2580000.00}
  ],
  "updatedAt": "<instant>"
}
```

`totals` là list theo currency thay vì ép toàn bộ catalog chỉ được có một currency.
