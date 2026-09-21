# RELIC V3 — Identity API

## Mục tiêu

V3 tạo primitive authentication đủ chắc để các phase Cart/Ordering gắn ownership theo `userId`.
Backend tự phát hành JWT access token và đồng thời validate Bearer token bằng Spring Security Resource Server.

## Endpoint

### Đăng ký

```http
POST /api/v1/auth/register
Content-Type: application/json

{
  "email": "owner@example.com",
  "password": "correct-horse-42"
}
```

Response `201` chứa `accessToken`, TTL và account hiện tại. Account mới luôn bắt đầu với role `CUSTOMER`.

### Đăng nhập

```http
POST /api/v1/auth/login
Content-Type: application/json

{
  "email": "owner@example.com",
  "password": "correct-horse-42"
}
```

### Account hiện tại

```http
GET /api/v1/auth/me
Authorization: Bearer <accessToken>
```

### Admin account listing

```http
GET /api/v1/admin/identity/users?page=0&size=20
Authorization: Bearer <adminAccessToken>
```

Rule `ADMIN` nằm tại `IdentityAdminService` bằng `@PreAuthorize`, không chỉ nằm ở URL matcher.

## Local ADMIN bootstrap

RELIC không commit password admin mặc định. Khi cần demo local:

```text
RELIC_BOOTSTRAP_ADMIN_EMAIL=admin@relic.local
RELIC_BOOTSTRAP_ADMIN_PASSWORD=<password-local-cua-ban>
```

Bean bootstrap chỉ hoạt động ở profile `local` và chỉ tạo account khi cả hai biến được truyền.

## JWT config

```text
RELIC_JWT_ISSUER=relic-backend
RELIC_JWT_ACCESS_TOKEN_TTL=PT15M
RELIC_JWT_SECRET=<secret-rieng-cua-moi-truong>
```

`RELIC_JWT_SECRET` production phải override giá trị local-dev trong `application.yml` và dài tối thiểu 32 byte cho HS256.

## Ownership cho Cart/Order

Không làm:

```java
SecurityContextHolder.getContext()...
JwtAuthenticationToken ...
```

trong Cart hoặc Ordering.

Thay vào đó dependency lên public API:

```java
IdentityContext.Actor actor = identityContext.requireCurrentActor();
UUID ownerId = actor.userId();
```

Nhờ vậy sau này đổi JWT sang authorization server/OIDC không buộc domain Cart/Order đổi theo.
