# RELIC — Bàn giao Ưu tiên 1: Google Login

## Phạm vi đã sửa

- Backend: Google ID-token verification (Google JWK/RS256, issuer, aud, azp, email_verified), API Google sign-in và explicit Google link, tài khoản Google-only, giữ quyền và RELIC JWT.
- Database: Flyway `V7__google_login_identities.sql`.
- Frontend: khu vực Account với nút Google Identity Services, form đăng nhập local để liên kết account, trạng thái đăng nhập/đăng xuất.
- Tests: `GoogleIdTokenVerifierTest` và `GoogleIdentityPostgresIntegrationTest`.
- Cấu hình: `GOOGLE_CLIENT_ID` (backend), `VITE_GOOGLE_CLIENT_ID` (frontend).

## Tình trạng kiểm tra trong môi trường xuất file

- ✅ `node node_modules/typescript/bin/tsc -b` — pass.
- ⚠️ Maven/Java test: **chưa chạy được**. Maven wrapper thử tải `apache-maven-3.9.16-bin.zip` nhưng môi trường hiện tại không truy cập được repository Maven; không có Maven cài sẵn.
- ⚠️ Full `vite build`: chưa chạy được trong môi trường Linux này do ZIP gốc chứa native Rolldown cho Windows, không có Linux binding. Trên máy dùng Windows, chạy `npm install` rồi `npm run build` để xác nhận.
- ⚠️ Chưa kiểm thử popup Google với Client ID thật vì dự án không có Google credentials. Làm theo `docs/google-login.md`.

## File ZIP

Đây là **source code** (loại bỏ `frontend/node_modules`, `frontend/dist`, `backend/target` để nhẹ và tránh gửi binary máy khác). Cài dependencies bằng Maven wrapper/npm như trong hướng dẫn.
