# RELIC — Google Login (Google Identity Services / OpenID Connect)

## Đã triển khai

- Frontend React hiển thị nút **Sign in with Google** từ Google Identity Services (popup).
- Google trả `credential` (ID token); frontend **POST** token tới backend qua JSON/HTTPS (`/api/v1/auth/google`), **không** gắn token vào URL.
- Backend kiểm tra chữ ký RS256 với public JWK của Google, `exp/nbf`, issuer Google, `aud` trùng OAuth Web Client ID, `email_verified = true`, và dùng `sub` (không dùng email) làm định danh Google ổn định.
- Lần đầu: tạo `UserAccount` mới, `password_hash=NULL`, role mặc định `CUSTOMER`, tạo liên kết `google_identities`.
- Lần sau: tìm liên kết bằng Google `sub`, dùng lại **cùng userId và roles**, phát JWT RELIC 15 phút. Endpoint `/api/v1/auth/me` và RBAC hoạt động như với tài khoản mật khẩu.
- Nếu email đã đăng ký theo cách cũ, **không tự liên kết**. Đăng nhập email/mật khẩu cũ và dùng Google button để gọi `/api/v1/auth/google/link`, sau đó có thể đăng nhập Google bình thường.
- Tài khoản DISABLED không thể dùng Google đăng nhập.
- Flyway `V7__google_login_identities.sql` sửa cột password nullable, tạo bảng liên kết với unique `(google_subject)` và unique `(user_id)`.

**Lưu ý:** Đây là luồng **Google Identity Services / OpenID Connect ID token** từ popup (không phải server-side OAuth authorization-code flow). Đủ phục vụ chức năng đăng nhập Gmail/Google, không xin quyền đọc Gmail hay cần Client Secret. Nếu yêu cầu cụ thể `oauth2Login()`/authorization code, đó là một luồng khác.

## 1. Tạo Google Web Client ID

1. Vào [Google Cloud Console](https://console.cloud.google.com/apis/credentials), chọn/tạo project.
2. Cấu hình màn hình cấp quyền Google Auth Platform/OAuth consent screen (nếu đang Testing, thêm Gmail cần thử vào danh sách test users theo cấu hình console).
3. Tạo **OAuth client ID** loại **Web application**.
4. Ở **Authorized JavaScript origins** thêm chính xác `http://localhost:5173`. Nếu dùng tunnel bạn đã gửi, thêm `https://arrow-soul-forests-kirk.trycloudflare.com`; khi URL `trycloudflare.com` đổi, cập nhật origin tại đây theo URL mới. Triển khai thật: thêm origin frontend HTTPS tương ứng (ví dụ `https://your-domain.com`).
5. Với GIS JavaScript **popup + callback** đang dùng, không cần điền redirect URI backend. Copy **Client ID** (dạng `....apps.googleusercontent.com`).
6. Không commit secret, JWT thật, `.env` lên Git. `GOOGLE_CLIENT_ID` là **public client ID**, không phải Client Secret.

Frontend RELIC đọc Client ID từ `GET /api/v1/auth/config`; chỉ cần đặt `GOOGLE_CLIENT_ID` cho backend rồi khởi động lại backend/container. Với Docker, build frontend lại nếu đổi API base URL. Khi frontend và API cùng origin qua Nginx `/api` proxy, để `VITE_API_BASE_URL` trống. Nếu API ở host khác, đặt `VITE_API_BASE_URL` thành URL HTTPS công khai của API và thêm origin frontend vào `RELIC_CORS_ALLOWED_ORIGINS` backend.

## 2. Cấu hình chạy local Windows PowerShell

Khởi động PostgreSQL/Redis/RabbitMQ theo `infra/docker-compose.yml` (tạo `infra/.env` từ `infra/.env.example`):

```powershell
cd infra
Copy-Item .env.example .env
# Kiểm tra các biến ở infra/.env rồi chạy:
docker compose up -d
```

Cấu hình biến môi trường cho backend trong terminal sẽ chạy Maven:

```powershell
$env:GOOGLE_CLIENT_ID="<client-id>.apps.googleusercontent.com"
cd ..\backend
.\mvnw.cmd spring-boot:run
```

Cấu hình frontend **cùng** Client ID:

```powershell
cd frontend
Copy-Item .env.example .env
# Sửa frontend/.env thành:
# VITE_API_BASE_URL=http://localhost:8080
# VITE_GOOGLE_CLIENT_ID=<client-id>.apps.googleusercontent.com
npm install
npm run dev
```

Mở `http://localhost:5173`, vào mục **Account**, bấm Google Sign-In. Nếu đã có tài khoản email/mật khẩu, đăng nhập bằng form bên cạnh, sau đó chọn Google để **liên kết** trước.

Nếu `GOOGLE_CLIENT_ID` chưa được cấu hình ở backend, `/api/v1/auth/google` trả HTTP 503. Nếu frontend thiếu `VITE_GOOGLE_CLIENT_ID`, UI sẽ hiển thị thông báo thay vì nút Google. Khi đổi env của Vite cần restart dev server.

## 3. API

`POST /api/v1/auth/google` (public)

```json
{ "idToken": "<Google CredentialResponse.credential JWT>" }
```

Response giống `/api/v1/auth/login` (HTTP 200):

```json
{
  "tokenType": "Bearer",
  "accessToken": "<RELIC HS256 JWT>",
  "expiresInSeconds": 900,
  "account": {
    "id": "<uuid>",
    "email": "collector@gmail.com",
    "status": "ACTIVE",
    "roles": ["CUSTOMER"]
  }
}
```

`POST /api/v1/auth/google/link` (yêu cầu **RELIC JWT** có sẵn):

```http
Authorization: Bearer <relic-access-token>
Content-Type: application/json

{"idToken":"<Google credential>"}
```

Trả `AccountView` khi liên kết thành công; `409` nếu email đã thuộc account khác ở luồng signin, hoặc Google identity đã được liên kết; `401` nếu invalid token, account không còn hợp lệ, hoặc email không khớp ở luồng liên kết.

Sau Google Sign-In, các API cũ vẫn sử dụng:

```http
GET /api/v1/auth/me
Authorization: Bearer <relic-access-token>
```

## 4. Chạy kiểm thử

```powershell
cd backend
.\mvnw.cmd -Dtest=GoogleIdTokenVerifierTest test
# Cần Docker engine chạy cho PostgreSQL Testcontainers:
.\mvnw.cmd -Dtest=GoogleIdentityPostgresIntegrationTest test
```

- `GoogleIdTokenVerifierTest`: thử issuer/audience/email_verified/token sai, cấu hình thiếu.
- `GoogleIdentityPostgresIntegrationTest`: đăng nhập Google mới/cũ, cùng userId, Google-only không có mật khẩu, trùng email cần liên kết, bảo vệ link bằng Bearer, khóa account DISABLED. Test dùng mock verifier để không phụ thuộc tài khoản Google thật; các lớp HTTP/Security/JPA/DB là thật.
- Cuối cùng **kiểm tra thủ công** popup Google với Web Client ID thật, trình duyệt và mạng: test giả lập không thay thế được E2E với Google.

## 5. Giới hạn đã biết

- JWT nội bộ có TTL mặc định 15 phút; chưa có refresh token/đăng xuất server-side. Frontend lưu JWT vào `sessionStorage` theo tab, không lưu qua nhiều lần mở trình duyệt; phải đăng nhập lại khi token hết hạn.
- Frontend là bản demo identity, chưa phải giao diện đầy đủ 10 màn hình.
- Chỉ Google Sign-In, chưa có quyền đọc Gmail, Google Drive hoặc Facebook Login.
- Phải dùng HTTPS ở môi trường production, CSP phù hợp và không log token.
