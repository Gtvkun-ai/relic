# Minh chứng giao diện RELIC — yêu cầu mục 7

## Phạm vi chụp

- Chụp bản chạy local tại `http://localhost:5173` vào ngày 30/11/2026.
- Desktop: 1536 × 816 px, 16 ảnh. Ảnh giữ thanh trình duyệt để thấy route đang mở.
- Mobile: hai ảnh ở viewport responsive giả lập 400 × 648 px, ảnh đã cắt sát vùng trang web.
- Tất cả ảnh được chụp ở phiên khách chưa đăng nhập. Không đưa email, access token hoặc dữ liệu tài khoản cá nhân vào bộ ảnh.
- Trang Account, Cart, Checkout, Payment và Orders hiển thị trạng thái chưa đăng nhập/chưa có đơn. Trang quản trị hiển thị chặn quyền. Đây là trạng thái truy cập đúng của phiên khách; muốn trình bày dữ liệu sau đăng nhập cần dùng tài khoản demo có role tương ứng và chụp bổ sung.
- Hai ảnh mobile được chụp trước lần rebuild frontend cuối. Sau đó CSS header cho viewport ≤420 px được chỉnh để đưa các liên kết hành động xuống một hàng riêng và frontend Docker đã build lại thành công; vì cửa sổ trình duyệt bị hệ thống che trong lần chụp cuối, bộ ảnh chưa được chụp lại để thể hiện chính xác khoảng cách header mới.
- Toàn bộ gallery được chụp trước lần làm mới giao diện V22. Dùng ảnh để đối chiếu route/quyền truy cập; chụp lại bộ ảnh trước khi nộp nếu cần minh họa đúng màu sắc và kiểu thẻ hiện tại.

## Danh mục ảnh

| # | Route | Màn hình/trạng thái | Kích thước | Ảnh |
|---:|---|---|---:|---|
| 1 | `#/home` | Trang chủ desktop | 1536 × 816 | [01-home.jpg](screenshots/01-home.jpg) |
| 2 | `#/catalog` | Danh mục và lưới sản phẩm | 1536 × 816 | [02-catalog.jpg](screenshots/02-catalog.jpg) |
| 3 | `#/product/field-recorder-miniature` | Chi tiết sản phẩm | 1536 × 816 | [03-product-detail.jpg](screenshots/03-product-detail.jpg) |
| 4 | `#/collections` | Danh sách bộ sưu tập | 1536 × 816 | [04-collections.jpg](screenshots/04-collections.jpg) |
| 5 | `#/drops` | Limited Drops | 1536 × 816 | [05-limited-drops.jpg](screenshots/05-limited-drops.jpg) |
| 6 | `#/login` | Đăng nhập | 1536 × 816 | [06-login.jpg](screenshots/06-login.jpg) |
| 7 | `#/register` | Tạo tài khoản | 1536 × 816 | [07-register.jpg](screenshots/07-register.jpg) |
| 8 | `#/account` | Account — yêu cầu đăng nhập | 1536 × 816 | [08-account-guest.jpg](screenshots/08-account-guest.jpg) |
| 9 | `#/cart` | Cart — yêu cầu đăng nhập | 1536 × 816 | [09-cart-guest.jpg](screenshots/09-cart-guest.jpg) |
| 10 | `#/checkout` | Checkout — chưa có đơn cần thanh toán | 1536 × 816 | [10-checkout-guest.jpg](screenshots/10-checkout-guest.jpg) |
| 11 | `#/payment` | Payment — yêu cầu đăng nhập | 1536 × 816 | [11-payment-guest.jpg](screenshots/11-payment-guest.jpg) |
| 12 | `#/orders` | Orders — danh sách trống cho khách | 1536 × 816 | [12-orders-guest.jpg](screenshots/12-orders-guest.jpg) |
| 13 | `#/admin/products` | Quản lý sản phẩm — chặn quyền | 1536 × 816 | [13-admin-products-guest.jpg](screenshots/13-admin-products-guest.jpg) |
| 14 | `#/admin/orders` | Quản lý đơn hàng — chặn quyền | 1536 × 816 | [14-admin-orders-guest.jpg](screenshots/14-admin-orders-guest.jpg) |
| 15 | `#/admin/catalog-dashboard` | Catalog dashboard — chặn quyền | 1536 × 816 | [15-admin-catalog-guest.jpg](screenshots/15-admin-catalog-guest.jpg) |
| 16 | `#/admin/payments` | Đối soát VNPay — yêu cầu Admin | 1536 × 816 | [16-admin-payments-guest.jpg](screenshots/16-admin-payments-guest.jpg) |
| 17 | `#/home` | Trang chủ mobile | 400 × 648 | [17-home-mobile.png](screenshots/17-home-mobile.png) |
| 18 | `#/catalog` | Catalog mobile, lưới sản phẩm một cột | 400 × 648 | [18-catalog-mobile.png](screenshots/18-catalog-mobile.png) |

Ảnh bổ sung [desktop-home.jpg](screenshots/desktop-home.jpg) có kích thước 1440 × 960 px. Ảnh này được giữ lại riêng và không tính trong 16 ảnh desktop chính vì trạng thái kiểm tra tồn kho tại thời điểm chụp đang báo kết nối gián đoạn; dùng `01-home.jpg` làm ảnh trang chủ desktop chính.

## Kiểm kê 25 mẫu route

| Nhóm | Route patterns | Số mẫu | Điều kiện truy cập |
|---|---|---:|---|
| Cửa hàng | `#/home`, `#/catalog`, `#/product/{slug}`, `#/collections`, `#/collection/{slug}`, `#/drops` | 6 | Công khai |
| Khách hàng | `#/login`, `#/register`, `#/account`, `#/cart`, `#/checkout`, `#/payment`, `#/orders`, `#/order/{id}`, `#/notices`, `#/certificates` | 10 | Dữ liệu mua hàng cần đăng nhập; `notices` và `certificates` yêu cầu `CUSTOMER` |
| Merchant/Admin | `#/admin/products`, `#/admin/inventory`, `#/admin/orders`, `#/admin/drops`, `#/admin/analytics`, `#/admin/catalog-dashboard` | 6 | `MERCHANT` hoặc `ADMIN` |
| Admin | `#/admin/users`, `#/admin/payments`, `#/admin/reports` | 3 | `ADMIN` |
| **Tổng** | **25 mẫu route** | **25** | Parameter `{slug}` và `{id}` tạo nhiều trang nội dung theo dữ liệu |

Các route và quyền được đối chiếu với `frontend/src/App.tsx`. Các breakpoint responsive được khai báo trong `frontend/src/App.css` ở 1060 px và 680 px.
