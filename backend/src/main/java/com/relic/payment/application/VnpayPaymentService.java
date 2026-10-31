package com.relic.payment.application;

import com.relic.identity.IdentityContext;
import com.relic.ordering.OrderPayments;
import com.relic.payment.domain.VnpayPayment;
import com.relic.payment.infrastructure.VnpayPaymentRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.time.ZonedDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@Service
public class VnpayPaymentService {
    private static final ZoneId VIETNAM = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter VN_DATE = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");
    private final VnpayPaymentRepository payments;
    private final OrderPayments ordering;
    private final IdentityContext identity;
    private final VnpaySigner signer;
    private final String tmnCode, secret, payUrl, returnUrl, frontendUrl;

    public VnpayPaymentService(VnpayPaymentRepository payments, OrderPayments ordering,
            IdentityContext identity, VnpaySigner signer,
            @Value("${relic.payment.vnpay.tmn-code:}") String tmnCode,
            @Value("${relic.payment.vnpay.hash-secret:}") String secret,
            @Value("${relic.payment.vnpay.pay-url:https://sandbox.vnpayment.vn/paymentv2/vpcpay.html}") String payUrl,
            @Value("${relic.payment.vnpay.return-url:http://localhost:8080/api/v1/payments/vnpay/return}") String returnUrl,
            @Value("${relic.payment.vnpay.frontend-url:http://localhost:5173/}") String frontendUrl) {
        this.payments = payments; this.ordering = ordering; this.identity = identity;
        this.signer = signer; this.tmnCode = tmnCode; this.secret = secret;
        this.payUrl = payUrl; this.returnUrl = returnUrl; this.frontendUrl = frontendUrl;
    }

    public record StartResponse(UUID orderId, String txnRef, String status, String paymentUrl) { }
    public record StatusResponse(UUID orderId, String txnRef, String status, long amountVnd, String responseCode) { }
    public record IpnResponse(String RspCode, String Message) { }
    public record ReturnResult(String txnRef, boolean validSignature, String responseCode) { }

    @Transactional
    @PreAuthorize("hasRole('CUSTOMER')")
    public StartResponse start(UUID orderId, String clientIp) {
        checkConfigured();
        UUID userId = identity.requireCurrentActor().userId();
        var order = ordering.beginOnlinePayment(orderId, userId);
        if (!"VND".equalsIgnoreCase(order.currency())) {
            throw new PaymentException("UNSUPPORTED_CURRENCY", "VNPay only accepts VND");
        }
        final long amountVnd;
        try {
            // VND does not have fractional cents; store actual VND in DB.
            amountVnd = order.subtotal().longValueExact();
        } catch (ArithmeticException e) {
            throw new PaymentException("INVALID_AMOUNT", "Invalid order amount");
        }
        if (amountVnd <= 0 || amountVnd > 9_999_999_999L) {
            throw new PaymentException("INVALID_AMOUNT", "VNPay amount must be positive and fit 12 digits");
        }
        String ref = UUID.randomUUID().toString().replace("-", "");
        payments.saveAndFlush(VnpayPayment.create(orderId, userId, ref, amountVnd));
        var now = ZonedDateTime.now(VIETNAM);
        Map<String, String> query = new LinkedHashMap<>();
        query.put("vnp_Version", "2.1.0");
        query.put("vnp_Command", "pay");
        query.put("vnp_TmnCode", tmnCode);
        query.put("vnp_Amount", Long.toString(Math.multiplyExact(amountVnd, 100)));
        query.put("vnp_CurrCode", "VND");
        query.put("vnp_TxnRef", ref);
        query.put("vnp_OrderInfo", "Thanh toan don hang RELIC " + orderId);
        query.put("vnp_OrderType", "other");
        query.put("vnp_Locale", "vn");
        query.put("vnp_ReturnUrl", returnUrl);
        query.put("vnp_IpAddr", clientIp == null || clientIp.isBlank() ? "127.0.0.1" : clientIp);
        query.put("vnp_CreateDate", VN_DATE.format(now));
        query.put("vnp_ExpireDate", VN_DATE.format(now.plusMinutes(15)));
        String canonical = signer.canonical(query);
        String signature = signer.sign(query, secret);
        return new StartResponse(orderId, ref, "PENDING", payUrl + "?" + canonical + "&vnp_SecureHash=" + signature);
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasRole('CUSTOMER')")
    public StatusResponse status(UUID orderId) {
        UUID userId = identity.requireCurrentActor().userId();
        var p = payments.findByOrderIdAndOwnerId(orderId, userId)
                .orElseThrow(() -> new PaymentException("PAYMENT_NOT_FOUND", "Payment not found"));
        return new StatusResponse(p.getOrderId(), p.getTxnRef(), p.getStatus().name(), p.getAmountVnd(), p.getResponseCode());
    }

    /** IPN only; invoked by VNPay server, NEVER by browser return URL. */
    @Transactional
    public IpnResponse processIpn(Map<String, String> query) {
        if (!signer.verify(query, secret)) return new IpnResponse("97", "Invalid Checksum");
        if (!tmnCode.equals(query.get("vnp_TmnCode"))) return new IpnResponse("99", "Invalid merchant");
        if (query.containsKey("vnp_CurrCode") && !"VND".equals(query.get("vnp_CurrCode")))
            return new IpnResponse("04", "Invalid currency");
        var payment = payments.findLockedByTxnRef(query.getOrDefault("vnp_TxnRef", ""));
        if (payment.isEmpty()) return new IpnResponse("01", "Order not found");
        var p = payment.get();
        if (!Long.toString(Math.multiplyExact(p.getAmountVnd(), 100)).equals(query.get("vnp_Amount")))
            return new IpnResponse("04", "Invalid amount");
        if (p.getStatus() != VnpayPayment.Status.PENDING)
            return new IpnResponse("02", "Order already confirmed");
        String responseCode = query.get("vnp_ResponseCode");
        String transactionStatus = query.get("vnp_TransactionStatus");
        if (responseCode == null || transactionStatus == null) return new IpnResponse("99", "Missing response status");
        boolean succeeded = "00".equals(responseCode) && "00".equals(transactionStatus);
        // Both order stock transition and payment status update share one DB transaction.
        ordering.settleOnlinePayment(p.getOrderId(), succeeded);
        p.settle(succeeded, query.get("vnp_TransactionNo"), responseCode);
        payments.saveAndFlush(p);
        return new IpnResponse("00", "Confirm Success");
    }

    public ReturnResult inspectReturn(Map<String, String> query) {
        return new ReturnResult(query.getOrDefault("vnp_TxnRef", ""),
                signer.verify(query, secret) && tmnCode.equals(query.get("vnp_TmnCode")),
                query.getOrDefault("vnp_ResponseCode", ""));
    }
    public String frontendUrl() { return frontendUrl; }
    private void checkConfigured() {
        if (tmnCode == null || tmnCode.isBlank() || secret == null || secret.isBlank())
            throw new PaymentException("VNPAY_NOT_CONFIGURED", "Set VNPAY_TMN_CODE and VNPAY_HASH_SECRET");
    }
}
