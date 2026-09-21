# ADR 0004 — Cart ownership và price snapshot

## Trạng thái
Accepted — V4.

## Bối cảnh

Sau V3, RELIC đã có `IdentityContext` để xác định actor hiện tại. V4 cần một Cart đủ thật để chuẩn bị cho Ordering nhưng không được tạo coupling trực tiếp với Spring Security, Catalog entity hoặc Inventory persistence.

## Quyết định

1. Mỗi account có tối đa một `ACTIVE` cart.
2. Owner của cart luôn lấy từ `IdentityContext.requireCurrentActor().userId()`.
3. Client không được truyền `ownerId` khi đọc/sửa cart.
4. Cart phụ thuộc `CatalogProducts.findSellableProduct(...)` để lấy snapshot tên/slug/giá/currency.
5. Cart **không reserve stock**. Inventory chỉ được reserve trong checkout/Ordering phase.
6. `Cart` là aggregate root và dùng JPA `@Version` để phát hiện concurrent modification.
7. `cart_items` giữ price snapshot tạm thời để render subtotal, nhưng Ordering phải re-price/revalidate khi checkout.
8. Cart service yêu cầu role `CUSTOMER` bằng `@PreAuthorize`.

## Vì sao không reserve Inventory khi add-to-cart?

Nếu add-to-cart giữ stock, user có thể chiếm limited item chỉ bằng cách để nó trong giỏ. Khi chưa có reservation TTL/checkout lifecycle, hành vi đó vừa khó giải phóng stock vừa tạo UX xấu.

V4 vì vậy chỉ kiểm tra product còn `ACTIVE`; stock vẫn là nguồn sự thật của Inventory ở checkout.

## Vì sao snapshot product data vào cart item?

Cart không nên join trực tiếp bảng Catalog để render. Snapshot giúp read path đơn giản và giữ module boundary sạch.

Khi user add lại hoặc đổi quantity, snapshot được refresh từ Catalog. Tuy nhiên snapshot này không tạo cam kết giá. Order V5 sẽ lưu snapshot giao dịch độc lập.

## Concurrency

`carts.version` là optimistic lock token. Mọi mutation item đều touch aggregate root để Hibernate update version.
Nếu hai request sửa cùng version, request tới sau nhận conflict thay vì âm thầm overwrite cart state.

Partial unique index `uq_carts_one_active_per_owner` là hàng rào DB cho race tạo active cart đầu tiên.
