-- V20: Không sửa migration đã chạy. Giới hạn tần suất QueryDR theo giao dịch.
ALTER TABLE vnpay_payments ADD COLUMN next_check_at TIMESTAMPTZ;
CREATE INDEX idx_vnpay_reconciliation_pending ON vnpay_payments(created_at, next_check_at) WHERE status = 'PENDING';
