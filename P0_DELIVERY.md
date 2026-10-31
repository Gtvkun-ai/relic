# RELIC P0 — Bàn giao triển khai (01/11/2026)

## Phạm vi thực hiện

Bản này lấy `relic(2).zip` làm gốc, **không thay thế lại bằng ZIP VNPay cũ**. Đã hợp nhất các thay đổi VNPay v2.1.0, bổ sung P0 cho Spring Email, reservation TTL, tồn kho demo, quản trị cơ bản và storefront đa màn hình.

### Chức năng đã viết source

1. Google Login từ bản gốc được giữ nguyên. Cần GOOGLE_CLIENT_ID thật để kiểm thử trình duyệt.
2. VNPay Sandbox với HMAC-SHA512, giao dịch một lần mỗi order, Return URL chỉ hiển thị, IPN signed cập nhật Order+Inventory cùng transaction. Các order đang thanh toán online không được xác nhận hoặc hủy thủ công.
3. V8: `online_payment_started` và `vnpay_payments`.
4. V9: `reservation_expires_at`; job mỗi 60 giây hủy đơn chưa bắt đầu thanh toán sau 15 phút và giải phóng hàng. **Không tự hủy giao dịch VNPay đang PENDING:** phải bổ sung đối soát nhà cung cấp trước khi giải phóng hàng an toàn.
5. V10: worker Spring Email đọc `notification_intents` (đã có từ V6), SMTP qua `JavaMailSender`, tối đa 5 lần retry có backoff; mặc định tắt gửi, bật qua `RELIC_MAIL_ENABLED=true`.
6. Container Mailpit tùy chọn để thử email local (`docker compose --profile mail up -d`).
7. Stock demo chỉ seed cho bốn sản phẩm có sẵn, trên profile `local` và chỉ khi sản phẩm chưa có stock.
8. API: public inventory availability, Admin/Merchant khởi tạo stock, quản trị Product (create/update details/archive), xem tất cả Orders, Admin cấp role Merchant.
9. React hash-router gồm các màn hình: Home, Catalog, Collections, Collection Detail, Drops Preview, Product Detail, Login, Register, Account, Cart, Checkout, Payment Status, My Orders, Order Detail, Admin Products, Admin Inventory, Admin Orders, Admin Users. Responsive CSS mới.
10. Unit tests VNPay từ bản bàn giao trước và test Order Reservation Expiry.

### Kết quả xác minh trong môi trường hiện tại

- `node node_modules/typescript/bin/tsc -b`: **PASS**.
- `javac/java` smoke test độc lập cho `Order` (hết hạn, ngăn trả tiền muộn, không tự giải phóng online payment đang chờ), `VnpaySigner` (đúng chữ ký/chống sửa dữ liệu): **PASS**.
- **CHƯA xác nhận** Maven compilation, JUnit, Postgres Testcontainers, Flyway thực thi, chạy React/Vite trên trình duyệt, thanh toán VNPay thật hoặc SMTP E2E. Maven Wrapper không tải được Maven từ internet, và Vite `rolldown` native Linux binding không có trong `node_modules` được tạo trên Windows.
- Bản source bàn giao **không chứa `.env`, secrets, node_modules, .git, target`**.

## Các bước chạy trên Windows

1. Giải nén source. Trong `infra`, sao chép `.env.example` thành `.env` và điền thông số môi trường hiện có, sau đó `docker compose --profile mail up -d` để chạy PostgreSQL, Redis, RabbitMQ và Mailpit.
2. Trong `backend`, dùng PowerShell thiết lập env tương ứng (điền credential thật, không commit):
   ```powershell
   $env:GOOGLE_CLIENT_ID="<Google Web Client ID>"
   $env:VNPAY_TMN_CODE="<sandbox TMN code>"
   $env:VNPAY_HASH_SECRET="<sandbox secret>"
   $env:RELIC_MAIL_ENABLED="true"
   $env:RELIC_MAIL_FROM="no-reply@relic.local"
   $env:SMTP_HOST="localhost"
   $env:SMTP_PORT="1025"
   $env:SMTP_AUTH="false"
   $env:SMTP_STARTTLS="false"
   .\mvnw.cmd clean test
   .\mvnw.cmd spring-boot:run
   ```
   Mailpit nhận mail demo qua `http://localhost:8025` (email KHÔNG được gửi thật ra Internet).
3. Frontend:
   ```powershell
   cd frontend
   Copy-Item .env.example .env
   # Chỉnh VITE_GOOGLE_CLIENT_ID thật trong .env
   npm ci
   npm run build
   npm run dev
   ```
   Mở `http://localhost:5173/#/home` và kiểm tra các màn hình.
4. Flyway phải áp dụng V8, V9, V10 thành công; app dùng Hibernate `ddl-auto=validate`. **Không xóa database cũ khi nâng cấp**.
5. VNPay: vì provider không gọi được localhost, dùng public HTTPS tunnel cho `/api/v1/payments/vnpay/ipn`; khai báo cùng IPN URL trong cấu hình merchant VNPay. Nếu dùng tunnel để VNPay quay lại, đặt `VNPAY_RETURN_URL=https://.../api/v1/payments/vnpay/return`. Chỉ `vnpay_payments.status = SUCCEEDED` và `orders.status = CONFIRMED` sau IPN hợp lệ mới coi là thanh toán thành công.
6. Đăng nhập Google bằng Client ID thật; Google Cloud Console phải cho phép origin `http://localhost:5173`.

## Checklist kiểm thử E2E bắt buộc

- Google Login thật, linked account cũ, role USER/MERCHANT/ADMIN, không login nếu DISABLED.
- Profile local tự seed 4 products + inventory đúng size (120/60/250/80); không tạo stock trùng sau restart.
- Buyer thêm hàng, thay số lượng, checkout rồi thanh toán VNPay; stock từ reserved sang committed sau IPN 00/00.
- Tạo order không trả tiền và **không** bấm VNPay; sau 15 phút job hủy order và trả stock.
- VNPay PENDING quá hạn **không tự trả hàng**; phải có quy trình đối soát/hủy từ provider trước khi giải phóng.
- IPN sai chữ ký, sai số tiền, sai merchant, duplicate phải không làm thay đổi đơn sai.
- Return URL không đổi order status, Browser refresh Payment Status nhận kết quả từ API.
- Mailpit nhận ORDER_PLACED/CONFIRMED/CANCELLED, không gửi lặp khi listener nhận lại một event (outbox dedupe sourceEventId).
- Merchant tạo sản phẩm, tạo stock, xem đơn; Admin cấp quyền Merchant. Giao diện các trang riêng chạy được trên điện thoại/desktop.

## Phần còn thiếu để P1/P2 hoàn chỉnh

- Edition Drop có thời gian mở/đóng thực, giới hạn mua theo tài khoản, số series 001/100, certificate/QR xác thực và stock reservation theo lịch mở bán.
- VNPay QueryDR/reconciliation cho giao dịch provider đang PENDING quá hạn; trước khi thêm, KHÔNG cho job tự hủy online payment để tránh lỗi trả hàng sau khi khách đã trả tiền.
- Sửa Product/Collection UI nâng cao (hiện Admin sửa Product qua API, UI có create/archive); logistics, địa chỉ giao hàng, vận chuyển, hoàn tiền.
- Ảnh sản phẩm thực tế cần thay cho CSS artwork minh họa.
- Báo cáo cuối kỳ, AI, Cloud deployment/monitoring, và test E2E thực tế.

## Lưu ý quan trọng

- Không cho frontend dùng Return URL làm xác nhận thanh toán. Không công bố `VNPAY_HASH_SECRET`, SMTP password hay JWT secret lên Git.
- Không chạy local profile/credential mẫu trên Internet. Mailpit chỉ phục vụ demo local.
- Đây là bản code P0, **không phải tuyên bố hoàn thành 100% dự án**.
