-- Hàng giữ 15 phút từ checkout. KHÔNG tự hủy đơn đã bắt đầu thanh toán VNPay,
-- vì IPN đến muộn cần tra soát đối soát nhà cung cấp trước khi release stock.
ALTER TABLE orders ADD COLUMN reservation_expires_at TIMESTAMPTZ;
UPDATE orders SET reservation_expires_at = created_at + INTERVAL '15 minutes';
ALTER TABLE orders ALTER COLUMN reservation_expires_at SET NOT NULL;
CREATE INDEX idx_orders_expirable ON orders(reservation_expires_at)
    WHERE status = 'PENDING_CONFIRMATION' AND online_payment_started = FALSE;
