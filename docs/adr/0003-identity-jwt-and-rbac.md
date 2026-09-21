# ADR 0003 — Identity, JWT access token và RBAC

## Trạng thái
Accepted — V3.

## Quyết định

RELIC V3 dùng một `identity` application module sở hữu:

- `UserAccount` + role `CUSTOMER | MERCHANT | ADMIN`;
- password hash qua Spring Security `DelegatingPasswordEncoder`;
- access token JWT HS256 ngắn hạn (mặc định 15 phút);
- Bearer resource-server validation bằng Spring Security;
- method security `@PreAuthorize` cho rule nghiệp vụ RBAC;
- public contract `IdentityContext` để Cart/Ordering lấy `actorId` mà không import Spring Security.

JWT secret local chỉ phục vụ developer. Môi trường deploy phải truyền `RELIC_JWT_SECRET` riêng và đủ dài.

## Vì sao chưa có refresh token?

Refresh token kéo theo rotation, revoke, persistence và logout semantics. V3 chỉ cần một primitive authentication đủ chắc để bắt đầu ownership của Cart/Order. Khi session dài hạn trở thành use case thật, refresh token sẽ được thiết kế như một credential riêng thay vì thêm vội.

## Invariant bảo mật

1. Không lưu raw password.
2. Email được normalize lowercase trước persistence và DB cũng check invariant này.
3. Login trả cùng thông báo cho account không tồn tại, password sai và account bị disable.
4. JWT `sub` là UUID account, không phải email.
5. Roles trong JWT được map thành `ROLE_*`; rule quan trọng vẫn đặt ở service bằng method security.
6. Không có ADMIN hard-code trong source. Local bootstrap chỉ chạy khi developer chủ động truyền email + password qua env.

## Ownership cho V4/V5

Module Cart/Ordering sẽ phụ thuộc vào `identity` public API và gọi `IdentityContext.requireCurrentActor().userId()` để gắn owner. Chúng không parse JWT và không đọc `SecurityContextHolder` trực tiếp.
