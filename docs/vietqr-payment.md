# Thanh toán bằng VietQR trong RELIC

Checkout có hai lựa chọn: VNPay Sandbox và VietQR. VietQR được tạo ngay trong frontend bằng thư viện `vietqr`; số tiền lấy từ snapshot tổng tiền của đơn hàng, nội dung được tạo riêng theo đơn dưới dạng `RELIC` + 12 ký tự cuối của mã đơn. QR có dấu RELIC ở giữa để nhận diện.

## Tài khoản nhận

Theo thông tin trong ảnh tham khảo:

- Ngân hàng: MB Bank, BIN `970422`
- Chủ tài khoản: `LAM HAN DAT`
- Số tài khoản: `0794447631`

Cấu hình trong `infra/.env`:

```dotenv
VIETQR_BANK_BIN=970422
VIETQR_ACCOUNT_NUMBER=0794447631
VIETQR_ACCOUNT_NAME="LAM HAN DAT"
```

Backend trả ba thông tin công khai này cho tài khoản đã đăng nhập qua `GET /api/v1/payments/vietqr/config`. Frontend dùng chúng cùng số tiền và mã đơn để tạo QR. Không cần API key VietQR.

## Chạy thay đổi cấu hình

Từ thư mục `infra`:

```powershell
docker compose --profile app up -d --build backend frontend
```

## Xác nhận giao dịch

VietQR ở bản này điền sẵn thông tin chuyển khoản nhưng chưa nhận webhook/đối soát giao dịch từ ngân hàng. Vì vậy đơn vẫn chờ và quản trị viên cần kiểm tra giao dịch trước khi xác nhận đơn. Không chọn thanh toán VNPay nếu khách đã chuyển khoản VietQR để tránh thu tiền hai lần. Không được đánh dấu thanh toán thành công chỉ dựa trên trình duyệt hoặc ảnh chụp.
