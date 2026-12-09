# RELIC — Bộ kiểm thử bảo mật cục bộ (LOCAL-ONLY)

```
╔══════════════════════════════════════════════════════════════════════╗
║  ⚠  CHỈ DÙNG CHO RELIC CHẠY TRÊN MÁY CỦA BẠN (LOCAL DOCKER)  ⚠        ║
║                                                                        ║
║  Mục tiêu DUY NHẤT của bộ script này là kiểm thử "tính đúng dưới tấn   ║
║  công" của instance RELIC bạn TỰ chạy trên localhost.                  ║
║                                                                        ║
║  • Backend mặc định: http://localhost:8080                            ║
║  • Frontend mặc định: http://localhost:5173                           ║
║                                                                        ║
║  TUYỆT ĐỐI KHÔNG trỏ các script này vào:                              ║
║    – VPS / shared hosting đang chạy thật                              ║
║    – Cổng thanh toán VNPay thật (sandbox hay production)              ║
║    – Bất kỳ host nào bạn không sở hữu & không chạy biệt lập            ║
║                                                                        ║
║  Mọi script sẽ TỪ CHỐI chạy nếu target không phải localhost/127.0.0.1 ║
╚══════════════════════════════════════════════════════════════════════╝
```

Đây là bộ tự kiểm thử (authorized self-testing) trên ứng dụng đồ án của chính
sinh viên, chạy trên máy của mình. Nó tấn công bản RELIC trong Docker cục bộ để
chứng minh 4 phòng thủ lõi của đồ án hoạt động đúng — không phải để tấn công hệ
thống đã triển khai hay bên thứ ba.

## Bộ script chứng minh điều gì (map vào 4 luận điểm của đồ án)

| Script                | Luận điểm đồ án được kiểm chứng                                             |
|-----------------------|----------------------------------------------------------------------------|
| `race_oversell.py`    | **#1 Không oversell** — `@Version` + optimistic lock giữ tồn kho khi checkout đua nhau |
| `payment_forge.py`    | **#2 Return ≠ Settle** — IPN giả/sai chữ ký/sai số tiền KHÔNG làm order chuyển sang đã thanh toán |
| `failopen_abuse.py`   | **#4 Fail-open** — khi service phụ (AI) quá tải, checkout vẫn 2xx; assistant rơi về chế độ FILTER thay vì lỗi |
| `auth_attack.py`      | **Xác thực** — alg=none, leo thang claim, kid traversal, brute HS256 (gồm secret dev thật) đều bị chặn |
| `ai_inject.py`        | **Grounding AI** — prompt injection không bịa được sản phẩm/giá; model chỉ chọn trong tập UUID đã lọc sẵn |
| `graphql_probe.py`    | **Phân quyền GraphQL** — introspection & mutation admin bị chặn khi không có quyền ADMIN/MERCHANT |
| `recon.py`            | **Bề mặt tấn công** — các endpoint nhạy cảm (actuator, api-docs) bị khóa đúng |

## Lưu ý trung thực về kết quả

Chạy trên **một máy cục bộ** chỉ chứng minh **TÍNH ĐÚNG DƯỚI TẤN CÔNG**:
0 oversell, IPN giả bị từ chối, hệ thống fail-open. Nó **KHÔNG** chứng minh
năng lực chịu tải production (throughput, p99 latency, HA). Đừng trình bày kết
quả như một bài benchmark hiệu năng.

## Yêu cầu

- Python 3.11+ (đã test với 3.12)
- `pip install -r requirements.txt`
- RELIC đang chạy cục bộ qua Docker Compose (backend 8080, Postgres, Redis...).
- Một hoặc nhiều **bearer token của tài khoản CUSTOMER** của chính bạn.
- Với test oversell: một sản phẩm **tồn kho thấp** đã biết (productId + số lượng còn).
- Với test IPN: một `orderId` đang ở trạng thái PENDING thanh toán (tùy chọn: `VNPAY_HASH_SECRET` dev của bạn).

### Lấy token CUSTOMER

```bash
# Đăng ký (nếu chưa có tài khoản)
curl -X POST http://localhost:8080/api/v1/auth/register \
  -H "Content-Type: application/json" \
  -d '{"email":"me@relic.local","password":"password-123"}'

# Đăng nhập -> lấy accessToken trong JSON trả về (field "accessToken")
curl -X POST http://localhost:8080/api/v1/auth/login \
  -H "Content-Type: application/json" \
  -d '{"email":"me@relic.local","password":"password-123"}'
```

Response có dạng `{"tokenType":"Bearer","accessToken":"<JWT>","expiresInSeconds":900,"account":{...}}`.
Dùng giá trị `accessToken` làm bearer token.

### Lấy orderId PENDING (cho payment_forge.py)

Thêm sản phẩm vào giỏ rồi checkout; orderId nằm trong response checkout:

```bash
curl -X POST http://localhost:8080/api/v1/cart/items \
  -H "Authorization: Bearer <JWT>" -H "Content-Type: application/json" \
  -d '{"productId":"<UUID>","quantity":1}'

curl -X POST http://localhost:8080/api/v1/orders/checkout \
  -H "Authorization: Bearer <JWT>"
# -> field "orderId" trong JSON
```

## Thứ tự chạy đề xuất

```bash
pip install -r requirements.txt

# 1. Trinh sát bề mặt (không cần token)
python recon.py

# 2. Phân quyền GraphQL (tùy chọn token customer để test leo thang)
python graphql_probe.py --customer-token <JWT>

# 3. Tấn công xác thực (cần 1 token customer thật để so sánh)
python auth_attack.py --customer-token <JWT>

# 4. Grounding AI (cần token customer)
python ai_inject.py --customer-token <JWT>

# 5. Oversell đua checkout (cần nhiều token + sản phẩm tồn kho thấp)
python race_oversell.py --product-id <UUID> --stock 3 \
  --token <JWT1> --token <JWT2> --token <JWT3> --token <JWT4>

# 6. IPN giả (cần orderId PENDING; tùy chọn hash-secret dev)
python payment_forge.py --order-id <UUID> --amount-vnd 500000

# 7. Fail-open (cần token customer + sản phẩm có hàng để checkout thật)
python failopen_abuse.py --customer-token <JWT> --product-id <UUID>
```

Mỗi script in marker `[+]` (phòng thủ giữ vững) và `[!]` (phát hiện điểm yếu)
để tiện chụp màn hình đưa vào báo cáo.

## Chạy nhanh (Windows)

Thay vì tự lấy token / productId / orderId rồi dán vào từng lệnh, dùng
`bootstrap.py` để tự chuẩn bị, rồi `run-all.bat` (hoặc `run-all.ps1`) để chạy cả
7 script theo thứ tự, **dừng (`pause`) giữa mỗi bước** để bạn đọc/chụp kết quả.
Tất cả vẫn **CHỈ trỏ vào `http://localhost:8080`** (guard `_guard.py` từ chối host khác).

### `bootstrap.py` làm gì

```bat
python bootstrap.py                 REM 4 tài khoản CUSTOMER + chọn sản phẩm + tạo 1 đơn PENDING
python bootstrap.py --accounts 6    REM nhiều token hơn cho race test
python bootstrap.py --no-order      REM bỏ bước tạo đơn PENDING
```

- Đăng ký (hoặc đăng nhập nếu đã có) các tài khoản `sectest+1@relic.local` …
  `sectest+N@relic.local` qua `POST /api/v1/auth/register` rồi `POST /api/v1/auth/login`,
  lấy `accessToken` trong JSON (`IdentityModels.AuthResult`).
- Lấy catalog `GET /api/v1/products?size=50`, **ưu tiên sản phẩm limited-edition có
  `editionSize` nhỏ nhất** (gần "tồn kho thấp" nhất mà summary công khai cho biết),
  nếu không có thì lấy sản phẩm ACTIVE đầu tiên. In `productId` + `slug`.
- (Tùy chọn) tạo 1 đơn PENDING cho `payment_forge.py`: `POST /api/v1/cart/items`
  rồi `POST /api/v1/orders/checkout`, lấy `orderId` + `subtotal`
  (`OrderingModels.OrderView`). Nếu bước này lỗi (hết hàng / drop chưa mở / giỏ
  rỗng) thì bỏ qua kèm thông báo, không crash.

### `.env.local.bat` chứa gì

`bootstrap.py` ghi ra file `.env.local.bat` (dạng `set SECTEST_...`) để `.bat`
`call` hoặc `.ps1` nạp:

```bat
set SECTEST_TOKEN1=<JWT>      REM ... tới SECTEST_TOKEN4 (nhiều token cho race)
set SECTEST_PRODUCT_ID=<UUID>
set SECTEST_SLUG=<slug>
set SECTEST_ORDER_ID=<UUID>   REM chỉ có khi tạo được đơn PENDING
set SECTEST_AMOUNT=<VND>      REM subtotal của đơn PENDING
```

> ⚠ `.env.local.bat` chứa **token sống (hết hạn ~15 phút)** → **KHÔNG commit**.
> File đã được thêm vào `.gitignore` của repo (`.agents/tasks/sectest/.env.local.bat`).
> Token hết hạn thì chỉ cần chạy lại `bootstrap.py`.

### Chạy cả bộ

```bat
REM Command Prompt / batch:
run-all.bat            REM bỏ qua pip install
run-all.bat /deps      REM chạy pip install -r requirements.txt trước
```

```powershell
# PowerShell (một số bạn quen PowerShell hơn):
.\run-all.ps1          # bỏ qua pip install
.\run-all.ps1 -Deps    # chạy pip install trước
```

Cả hai: in banner localhost-only → kiểm tra có `python` → (tùy chọn) cài
dependencies → chạy `bootstrap.py` → nạp biến → chạy lần lượt 7 script với đúng
cờ (dùng biến env), **dừng giữa mỗi bước**. Nếu một biến còn trống thì bỏ qua
script đó kèm thông báo rõ ràng thay vì chạy lệnh hỏng.

### Bạn vẫn phải tự đặt tay

- **`SECTEST_STOCK`** — catalog summary **không** lộ tồn kho còn lại, nên runner
  để tạm placeholder `3`. Trước khi diễn giải kết quả `race_oversell.py`, hãy đặt
  đúng số tồn kho thật (xem qua admin inventory / GraphQL admin / `/api/v1/admin/products`
  với tài khoản ADMIN/MERCHANT): `set SECTEST_STOCK=<số thật>` (batch) hoặc
  `$env:SECTEST_STOCK = '<số thật>'` (PowerShell).
- **`SECTEST_ORDER_ID` / `SECTEST_AMOUNT`** — nếu `bootstrap.py` không tạo được
  đơn PENDING (hết hàng / drop chưa mở), đặt tay nếu muốn chạy `payment_forge.py`.
- **`--hash-secret`** của `payment_forge.py` (biến thể "ký đúng nhưng sai số tiền")
  là tùy chọn và không nạp tự động; truyền tay nếu cần.

## Endpoint thật đã xác minh (từ source backend)

Tất cả path dùng base `/api/v1`, xác minh trực tiếp từ controller/service trong
`backend/src/main/java/com/relic/`:

- Catalog public: `GET /products`, `GET /products/{slug}`, `GET /collections`, `GET /drops` — `catalog/api/CatalogController.java`, `catalog/drop/DropController.java`
- Cart (auth): `POST /cart/items`, `PUT /cart/items/{productId}` — `cart/api/CartController.java`
- Checkout (auth, body RỖNG — đọc giỏ hiện tại): `POST /orders/checkout` → 201; conflict → 409 — `ordering/api/OrderingController.java`, `ordering/api/OrderingExceptionHandler.java`
- VNPay IPN: `GET /payments/vnpay/ipn?...` (GET + query, permitAll) — `payment/api/VnpayPaymentController.java`, `payment/application/VnpayPaymentService.java`, `payment/application/VnpaySigner.java`
- Assistant (auth): `POST /assistant/recommend` `{preference, maxBudget, limitedOnly}` — `catalog/api/CollectorAssistantController.java`, `catalog/application/CollectorAssistant.java`
- Auth: `POST /auth/login`, `GET /auth/me` — `identity/api/IdentityController.java`
- Admin: `GET /orders/admin`, `GET /admin/products`, `/admin/identity/users/...` — `ordering/api/OrderingController.java`, `catalog/api/CatalogAdminController.java`, `identity/api/IdentityAdminController.java`
- GraphQL admin: `POST /api/v1/admin/graphql` (ADMIN/MERCHANT, graphiql tắt) — `application.yml` (`spring.graphql.http.path`), `catalog/graphql/AdminCatalogGraphqlController.java`, `config/SecurityConfig.java`
- Health public: `GET /health` — `api/HealthController.java`
- Actuator: management port = `-1` (TẮT trên 8080), mọi `/actuator/**` → `denyAll` — `application.yml`, `config/SecurityConfig.java`
```
