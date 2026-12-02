package com.relic.payment.api;

import com.relic.payment.application.VnpayPaymentService;
import com.relic.payment.application.PaymentException;
import com.relic.ordering.OrderPaymentException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/payments")
public class VnpayPaymentController {
    private static final Logger log = LoggerFactory.getLogger(VnpayPaymentController.class);
    private final VnpayPaymentService service;
    public VnpayPaymentController(VnpayPaymentService service) { this.service = service; }

    @PostMapping("/vnpay/orders/{orderId}")
    public VnpayPaymentService.StartResponse start(@PathVariable UUID orderId, HttpServletRequest request) {
        // Use remoteAddr instead of trusting unvalidated X-Forwarded-For supplied by the caller.
        return service.start(orderId, request.getRemoteAddr());
    }

    @GetMapping("/admin/pending")
    @org.springframework.security.access.prepost.PreAuthorize("hasRole('ADMIN')")
    public java.util.List<VnpayPaymentService.PendingReview> pending(@RequestParam(defaultValue="0") int page) {
        return service.pendingReview(page);
    }

    @GetMapping("/admin/orders/{orderId}")
    @org.springframework.security.access.prepost.PreAuthorize("hasAnyRole('ADMIN','MERCHANT')")
    public ResponseEntity<VnpayPaymentService.AdminPaymentDetail> adminPaymentForOrder(@PathVariable UUID orderId) {
        return service.adminPaymentForOrder(orderId)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }
    @GetMapping("/vnpay/configured")
    public Map<String, Boolean> configured() { return Map.of("configured", service.configured()); }

    @GetMapping("/orders/{orderId}")
    public VnpayPaymentService.StatusResponse status(@PathVariable UUID orderId) {
        return service.status(orderId);
    }

    @GetMapping("/references/{ref}")
    public VnpayPaymentService.StatusResponse statusByReference(@PathVariable String ref) {
        return service.statusByReference(ref);
    }

    @GetMapping("/vnpay/ipn")
    public VnpayPaymentService.IpnResponse ipn(@RequestParam Map<String, String> params) {
        try {
            return service.processIpn(params);
        } catch (RuntimeException failure) {
            // Do not acknowledge a failed DB transaction; VNPay may retry IPN.
            log.error("VNPay IPN settlement failed for txnRef={}", params.get("vnp_TxnRef"), failure);
            return new VnpayPaymentService.IpnResponse("99", "Settlement failed, please retry");
        }
    }

    @GetMapping("/vnpay/return")
    public ResponseEntity<Void> returned(@RequestParam Map<String, String> params) {
        var result = service.inspectReturn(params);
        // A signed browser return is informative only; never transitions stock/payment/order state.
        String separator = service.frontendUrl().contains("?") ? "&" : "?";
        String url = service.frontendUrl() + separator + "vnpayReturn="
                + (result.validSignature() ? "verified" : "invalid")
                + "&txnRef=" + URLEncoder.encode(result.txnRef(), StandardCharsets.UTF_8)
                + "&code=" + URLEncoder.encode(result.responseCode(), StandardCharsets.UTF_8) + "#/payment";
        return ResponseEntity.status(HttpStatus.FOUND).header(HttpHeaders.LOCATION, url).build();
    }

    @ExceptionHandler(OrderPaymentException.class)
    ResponseEntity<Map<String, String>> handleOrdering(OrderPaymentException e) {
        var status = e.reason() == OrderPaymentException.Reason.ORDER_NOT_FOUND
                ? HttpStatus.NOT_FOUND : HttpStatus.CONFLICT;
        return ResponseEntity.status(status).body(Map.of("code", "ORDER_" + e.reason().name(), "message", e.getMessage()));
    }

    @ExceptionHandler(PaymentException.class)
    ResponseEntity<Map<String, String>> handlePayment(PaymentException e) {
        HttpStatus status = switch (e.code()) {
            case "INVALID_PAGE" -> HttpStatus.BAD_REQUEST;
            case "PAYMENT_NOT_FOUND" -> HttpStatus.NOT_FOUND;
            case "VNPAY_NOT_CONFIGURED" -> HttpStatus.SERVICE_UNAVAILABLE;
            default -> HttpStatus.CONFLICT;
        };
        return ResponseEntity.status(status).body(Map.of("code", e.code(), "message", e.getMessage()));
    }
}
