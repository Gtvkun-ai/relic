package com.relic.ordering.application;

import com.relic.ordering.infrastructure.OrderRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Bỏ giữ hàng khi KHÔNG bắt đầu thanh toán trong 15 phút; VNPay pending do VnpayReconciliationJob xử lý riêng; không tự nhả kho khi chưa rõ kết quả. */
@Component
public class OrderReservationExpiryJob {
    private static final Logger log = LoggerFactory.getLogger(OrderReservationExpiryJob.class);
    private final OrderRepository orders;
    private final OrderingService ordering;
    public OrderReservationExpiryJob(OrderRepository orders, OrderingService ordering) {
        this.orders = orders; this.ordering = ordering;
    }
    @Scheduled(fixedDelayString = "${relic.ordering.expiry-check-delay-ms:60000}")
    public void expire() {
        for (var id : orders.findExpiredUnpaidIds()) {
            try { ordering.expireUnstartedOrder(id); }
            catch (RuntimeException e) { log.warn("Cannot expire unpaid reservation orderId={}", id, e); }
        }
    }
}
