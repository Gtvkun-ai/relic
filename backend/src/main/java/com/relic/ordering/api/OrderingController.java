package com.relic.ordering.api;

import com.relic.ordering.application.OrderingModels;
import com.relic.ordering.application.OrderingService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/orders")
public class OrderingController {

    private final OrderingService orderingService;

    public OrderingController(OrderingService orderingService) {
        this.orderingService = orderingService;
    }

    @GetMapping("/admin")
    List<OrderingModels.OrderView> allOrders() { return orderingService.allOrders(); }

    @PostMapping("/checkout")
    @ResponseStatus(HttpStatus.CREATED)
    OrderingModels.OrderView checkout() {
        return orderingService.checkout();
    }

    @GetMapping
    List<OrderingModels.OrderView> myOrders() {
        return orderingService.currentCustomersOrders();
    }

    @GetMapping("/{orderId}")
    OrderingModels.OrderView myOrder(@PathVariable UUID orderId) {
        return orderingService.currentCustomersOrder(orderId);
    }

    @PostMapping("/{orderId}/cancel")
    OrderingModels.OrderView cancel(@PathVariable UUID orderId) {
        return orderingService.cancel(orderId);
    }

    /**
     * V5 chưa có payment provider thật. Endpoint này đại diện cho bước downstream đã xác nhận giao dịch;
     * chỉ MERCHANT/ADMIN được gọi, CUSTOMER tuyệt đối không thể tự đánh dấu order thành CONFIRMED.
     */
    @PostMapping("/{orderId}/confirm")
    OrderingModels.OrderView confirm(@PathVariable UUID orderId) {
        return orderingService.confirm(orderId);
    }

    /** Demo-only VietQR confirmation for the signed-in customer who owns the order. */
    @PostMapping("/{orderId}/confirm-vietqr")
    OrderingModels.OrderView confirmVietQrPayment(@PathVariable UUID orderId) {
        return orderingService.confirmVietQrPayment(orderId);
    }
}
