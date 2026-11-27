-- V13: tối ưu truy vấn báo cáo đơn đã xác nhận theo khoảng thời gian.
-- Không thay đổi dữ liệu, không cấp lại chứng nhận V12.
CREATE INDEX idx_orders_confirmed_at ON orders(confirmed_at) WHERE status = 'CONFIRMED';
