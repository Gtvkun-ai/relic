# Minh chứng giao diện RELIC — Bộ ảnh V22 Obsidian & Gold + Admin Suite

## Phạm vi chụp

- Chụp trực tiếp trên VPS triển khai thực tế tại `https://relic-85-211-248-166.sslip.io` vào ngày **02/12/2026** bằng Playwright Chromium (bộ storefront mới, **Spring AI Collector Assistant `mode: AI`** và **Admin Back Office Suite**).
- **Desktop Storefront & Spring AI:** `1440 × 900 px`, trạng thái `VAULT LIVE` đồng bộ tồn kho thành công, ảnh thật (poster/figure) + kết quả thực tế `Gợi ý theo sở thích bằng Spring AI.` (`ai-collector-assistant.jpg`).
- **Mobile Responsive:** `400 × 820 px @2x` (2 ảnh `#/home` và `#/catalog`).
- **Admin Back Office Suite (đăng nhập tài khoản Admin trên VPS):** `1440 × 900 px` — Dashboard 6 KPI, Sản phẩm 2 chiều (form Sửa điền sẵn), Kho hàng (`on_hand / reserved / available` + Restock), Đơn hàng + Modal chi tiết (Buyer, Timeline 3 bước, giao dịch **VNPay Sandbox `SUCCEEDED`** mã phản hồi `00`), Người dùng (lọc, Cấp/Gỡ Merchant, Khoá/Mở), Drops, Analytics, Catalog GraphQL, Báo cáo PDF và Đối soát VNPay.

---

## 1. Admin Back Office Suite (Đã đăng nhập `ADMIN`)

| # | Route | Màn hình / Trạng thái | Kích thước | Ảnh |
|---:|---|---|---:|---|
| A1 | `#/admin` | Dashboard Tổng quan (6 KPI + cảnh báo) | 1440 × 900 | [admin-01-dashboard.jpg](screenshots/admin-01-dashboard.jpg) |
| A2 | `#/admin/products` | Quản lý sản phẩm (form Sửa điền sẵn + Lưu trữ/Kích hoạt) | 1440 × 900 | [admin-02-products.jpg](screenshots/admin-02-products.jpg) |
| A3 | `#/admin/inventory` | Kho hàng giới hạn (`on_hand` / `reserved` / `available` + Restock) | 1440 × 900 | [admin-03-inventory.jpg](screenshots/admin-03-inventory.jpg) |
| A4 | `#/admin/orders` | Quản lý đơn hàng (lọc trạng thái + phân trang) | 1440 × 900 | [admin-04-orders.jpg](screenshots/admin-04-orders.jpg) |
| A5 | `#/admin/orders` (Modal) | Chi tiết đơn hàng (Buyer, Vật phẩm, Timeline, Thanh toán) | 1440 × 900 | [admin-05-order-modal.jpg](screenshots/admin-05-order-modal.jpg) |
| A6 | `#/admin/users` | Quản lý người dùng (tìm email, lọc role/status, Merchant & Khoá) | 1440 × 900 | [admin-06-users.jpg](screenshots/admin-06-users.jpg) |
| A7 | `#/admin/drops` | Quản lý đợt mở bán giới hạn | 1440 × 900 | [admin-07-drops.jpg](screenshots/admin-07-drops.jpg) |
| A8 | `#/admin/analytics` | Kafka Analytics & Trending | 1440 × 900 | [admin-08-analytics.jpg](screenshots/admin-08-analytics.jpg) |
| A9 | `#/admin/catalog-dashboard` | Tổng quan Catalog (GraphQL) | 1440 × 900 | [admin-09-catalog-graphql.jpg](screenshots/admin-09-catalog-graphql.jpg) |
| A10 | `#/admin/reports` | Xuất báo cáo PDF (JasperReports 7) | 1440 × 900 | [admin-10-reports.jpg](screenshots/admin-10-reports.jpg) |
| A11 | `#/admin/payments` | Đối soát giao dịch VNPay đang chờ | 1440 × 900 | [admin-11-payments.jpg](screenshots/admin-11-payments.jpg) |

---

## 2. Storefront, Mobile & Trạng thái Chặn Quyền Khách

| # | Route | Màn hình / Trạng thái | Kích thước | Ảnh |
|---:|---|---|---:|---|
| 1 | `#/home` | Trang chủ desktop (Hero Spotlight + `VAULT LIVE`) | 1440 × 900 | [01-home.jpg](screenshots/01-home.jpg) |
| 2 | `#/catalog` | Danh mục và lưới sản phẩm | 1440 × 900 | [02-catalog.jpg](screenshots/02-catalog.jpg) |
| 3 | `#/product/godzilla-minus-one-poster` | Chi tiết sản phẩm & gallery | 1440 × 900 | [03-product-detail.jpg](screenshots/03-product-detail.jpg) |
| 4 | `#/collections` | Danh sách bộ sưu tập | 1440 × 900 | [04-collections.jpg](screenshots/04-collections.jpg) |
| 5 | `#/drops` | Limited Drops | 1440 × 900 | [05-limited-drops.jpg](screenshots/05-limited-drops.jpg) |
| 5b | `#/home` (AI) | Cố vấn sưu tầm riêng — Spring AI (`mode: AI`) | 1440 × 900 | [ai-collector-assistant.jpg](screenshots/ai-collector-assistant.jpg) |
| 6 | `#/login` | Đăng nhập (Password + Google) | 1440 × 900 | [06-login.jpg](screenshots/06-login.jpg) |
| 7 | `#/register` | Tạo tài khoản | 1440 × 900 | [07-register.jpg](screenshots/07-register.jpg) |
| 8 | `#/account` | Account — phiên khách | 1440 × 900 | [08-account-guest.jpg](screenshots/08-account-guest.jpg) |
| 9 | `#/cart` | Cart — phiên khách | 1440 × 900 | [09-cart-guest.jpg](screenshots/09-cart-guest.jpg) |
| 10 | `#/checkout` | Checkout — chưa có đơn | 1440 × 900 | [10-checkout-guest.jpg](screenshots/10-checkout-guest.jpg) |
| 11 | `#/payment` | Payment — yêu cầu đăng nhập | 1440 × 900 | [11-payment-guest.jpg](screenshots/11-payment-guest.jpg) |
| 12 | `#/orders` | Orders — phiên khách | 1440 × 900 | [12-orders-guest.jpg](screenshots/12-orders-guest.jpg) |
| 13 | `#/admin/products` | Quản lý sản phẩm — chặn quyền khách | 1440 × 900 | [13-admin-products-guest.jpg](screenshots/13-admin-products-guest.jpg) |
| 14 | `#/admin/orders` | Quản lý đơn hàng — chặn quyền khách | 1440 × 900 | [14-admin-orders-guest.jpg](screenshots/14-admin-orders-guest.jpg) |
| 15 | `#/admin/catalog-dashboard` | Catalog dashboard — chặn quyền khách | 1440 × 900 | [15-admin-catalog-guest.jpg](screenshots/15-admin-catalog-guest.jpg) |
| 16 | `#/admin/payments` | Đối soát VNPay — chặn quyền khách | 1440 × 900 | [16-admin-payments-guest.jpg](screenshots/16-admin-payments-guest.jpg) |
| 17 | `#/home` | Trang chủ mobile responsive | 400 × 820 @2x | [17-home-mobile.png](screenshots/17-home-mobile.png) |
| 18 | `#/catalog` | Catalog mobile responsive | 400 × 820 @2x | [18-catalog-mobile.png](screenshots/18-catalog-mobile.png) |

---

## Kiểm kê 27 mẫu route

| Nhóm | Route patterns | Số mẫu | Điều kiện truy cập |
|---|---|---:|---|
| Cửa hàng | `#/home`, `#/catalog`, `#/product/{slug}`, `#/collections`, `#/collection/{slug}`, `#/drops` | 6 | Công khai |
| Khách hàng | `#/login`, `#/register`, `#/account`, `#/cart`, `#/checkout`, `#/payment`, `#/orders`, `#/order/{id}`, `#/notices`, `#/certificates` | 10 | Đăng nhập (`notices` & `certificates` yêu cầu `CUSTOMER`) |
| Merchant / Admin | `#/admin`, `#/admin/dashboard`, `#/admin/products`, `#/admin/inventory`, `#/admin/orders`, `#/admin/drops`, `#/admin/analytics`, `#/admin/catalog-dashboard` | 8 | `MERCHANT` hoặc `ADMIN` |
| Admin | `#/admin/users`, `#/admin/payments`, `#/admin/reports` | 3 | `ADMIN` |
| **Tổng** | **27 mẫu route** | **27** | Đối chiếu từ `frontend/src/App.tsx` |
