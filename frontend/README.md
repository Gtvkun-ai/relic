# RELIC Frontend (React 19 + TypeScript + Vite)

Giao diện người dùng và khu quản trị cho nền tảng thương mại điện tử ấn bản giới hạn **RELIC**.

## Phát triển & Build

```bash
npm install
npm run dev       # Chạy Vite dev server tại http://localhost:5173
npm run lint      # Chạy oxlint
npm run build     # Kiểm tra TypeScript (tsc -b) và build production
```

## Kiểm thử Unit (Session)

```bash
node --experimental-strip-types --test tests/session.test.mjs
```

## Kiểm thử E2E (Playwright)

Bộ test E2E nằm trong `tests/e2e/` và kiểm thử trực tiếp trên trình duyệt thật (Chromium) các luồng chính:

- `catalog.spec.ts` — Trang chủ → Catalog → chi tiết sản phẩm.
- `auth.spec.ts` — Đăng ký tài khoản mới (email ngẫu nhiên) → đăng xuất → đăng nhập → trang Tài khoản hiển thị email và vai trò `CUSTOMER`.
- `checkout.spec.ts` — Đăng nhập → thêm sản phẩm còn hàng vào giỏ → kiểm tra giỏ hàng → checkout tạo đơn → trang thanh toán (VietQR / VNPay) → hủy đơn thử nghiệm để hoàn tồn kho.
- `assistant.spec.ts` — Collector Assistant trên trang chủ (chấp nhận cả chế độ `AI` và `FILTER` fallback, không lỗi).
- `admin.spec.ts` — Đăng nhập tài khoản admin bootstrap → truy cập `#/admin` → kiểm tra Dashboard quản trị.

### Điều kiện tiên quyết

> **Lưu ý:** Bộ E2E test gọi API thật, do đó **bắt buộc hệ thống (Backend `http://localhost:8080` + Frontend `http://localhost:5173`, cùng hạ tầng PostgreSQL/Redis/...)** phải đang chạy trước khi chạy test (bằng Docker Compose trong `infra/` hoặc chạy local).
>
> Nếu chưa chạy frontend ở cổng `5173` và không đặt `E2E_BASE_URL`, Playwright sẽ tự khởi động `npm run dev` (nhưng backend vẫn cần chạy sẵn).

### Cài đặt trình duyệt và chạy test

```bash
npm install
npx playwright install chromium
npm run test:e2e
```

Mở giao diện tương tác của Playwright:

```bash
npm run test:e2e:ui
```

### Biến môi trường tùy chọn

- `E2E_BASE_URL`: URL frontend mục tiêu (mặc định `http://localhost:5173`).
- `E2E_ADMIN_EMAIL` / `E2E_ADMIN_PASSWORD`: tài khoản admin bootstrap dùng cho `admin.spec.ts` (mặc định `admin@relic.local` / `admin-secret-2026`).

Mỗi test khách hàng tự tạo email ngẫu nhiên mới nên không phụ thuộc dữ liệu tài khoản có sẵn.
