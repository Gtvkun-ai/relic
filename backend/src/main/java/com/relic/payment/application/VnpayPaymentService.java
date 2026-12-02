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
    public record PendingReview(UUID orderId, String txnRef, long amountVnd, java.time.Instant createdAt, java.time.Instant nextCheckAt) {}
    public record AdminPaymentDetail(
            UUID orderId,
            String txnRef,
            String status,
            long amountVnd,
            String providerTransactionNo,
            String responseCode,
            java.time.Instant createdAt,
            java.time.Instant nextCheckAt,
            java.time.Instant settledAt
    ) {}
    @Transactional(readOnly = true)
    @PreAuthorize("hasRole('ADMIN')")
    public java.util.List<PendingReview> pendingReview(int page) {
        if (page < 0 || page > 10000) throw new PaymentException("INVALID_PAGE", "Invalid page");
        return payments.findByStatusOrderByCreatedAtAscIdAsc(VnpayPayment.Status.PENDING, org.springframework.data.domain.PageRequest.of(page,50)).stream()
                .map(p -> new PendingReview(p.getOrderId(),p.getTxnRef(),p.getAmountVnd(),p.getCreatedAt(),p.getNextCheckAt())).toList();
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAnyRole('ADMIN','MERCHANT')")
    public java.util.Optional<AdminPaymentDetail> adminPaymentForOrder(UUID orderId) {
        return payments.findByOrderId(orderId).map(p -> new AdminPaymentDetail(
                p.getOrderId(),
                p.getTxnRef(),
                p.getStatus().name(),
                p.getAmountVnd(),
                p.getProviderTransactionNo(),
                p.getResponseCode(),
                p.getCreatedAt(),
                p.getNextCheckAt(),
                p.getSettledAt()
        ));
    }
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
        var now = ZonedDateTime.now(VIETNAM).withNano(0);
        // Lưu đúng thời điểm vnp_CreateDate để QueryDR không lệch giây.
        payments.saveAndFlush(VnpayPayment.create(orderId, userId, ref, amountVnd, now.toInstant()));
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

    @Transactional(readOnly = true)
    @PreAuthorize("hasRole('CUSTOMER')")
    public StatusResponse statusByReference(String ref) {
        var p = payments.findByTxnRefAndOwnerId(ref, identity.requireCurrentActor().userId())
                .orElseThrow(() -> new PaymentException("PAYMENT_NOT_FOUND", "Payment not found"));
        return new StatusResponse(p.getOrderId(), p.getTxnRef(), p.getStatus().name(), p.getAmountVnd(), p.getResponseCode());
    }

    @Transactional
    public boolean claimReconciliation(String ref, java.time.Instant now) {
        return payments.claim(ref, VnpayPayment.Status.PENDING, now, now.plusSeconds(360)) == 1;
    }

    // Chỉ job nội bộ gọi sau khi QueryDR xác thực. Khóa cùng hàng với IPN, tránh xử lý hai lần.
    @Transactional
    public boolean settleReconciled(String ref, long amount, boolean success, String transactionNo) {
        var p = payments.findLockedByTxnRef(ref).orElseThrow();
        if (p.getStatus() != VnpayPayment.Status.PENDING || p.getAmountVnd() != amount) return false;
        if (!success && p.getCreatedAt().plusSeconds(900).isAfter(java.time.Instant.now())) return false;
        settle(p, success, transactionNo, success ? "00" : "02");
        return true;
    }

    private void settle(VnpayPayment p, boolean succeeded, String transactionNo, String responseCode) {
        ordering.settleOnlinePayment(p.getOrderId(), succeeded);
        p.settle(succeeded, transactionNo, responseCode);
        payments.saveAndFlush(p);
    }

    /** IPN only; invoked by VNPay server, NEVER by browser return URL. */
    @Transactional
    public IpnResponse processIpn(Map<String, String> query) {
        if (!validCredentials() || !signer.verify(query, secret)) return new IpnResponse("97", "Invalid Checksum");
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
        if (succeeded && !java.util.Objects.toString(query.get("vnp_TransactionNo"), "").matches("[0-9]{1,15}"))
            return new IpnResponse("99", "Missing provider transaction number");
        // Không nhả hàng với trạng thái chưa hoàn tất, đảo giao dịch, hoặc nghi ngờ gian lận.
        if (!succeeded && !("02".equals(transactionStatus) && !"00".equals(responseCode)))
            return new IpnResponse("99", "Non-final payment status; reconciliation required");
        settle(p, succeeded, query.get("vnp_TransactionNo"), responseCode);
        return new IpnResponse("00", "Confirm Success");
    }

    public ReturnResult inspectReturn(Map<String, String> query) {
        return new ReturnResult(query.getOrDefault("vnp_TxnRef", ""),
                validCredentials() && signer.verify(query, secret) && tmnCode.equals(query.get("vnp_TmnCode")),
                query.getOrDefault("vnp_ResponseCode", ""));
    }
    public String frontendUrl() { return frontendUrl; }
    // Chỉ chấp nhận cổng VNPAY sandbox chính thống (chống trỏ pay-url tới host lạ / SSRF).
    // VNPAY có 2 domain sandbox hợp lệ tùy đợt cấp merchant: vnpayment.vn và vnpaytest.vn.
    private static final java.util.Set<String> ALLOWED_PAY_URLS = java.util.Set.of(
            "https://sandbox.vnpayment.vn/paymentv2/vpcpay.html",
            "https://sandbox.vnpaytest.vn/paymentv2/vpcpay.html");
    public boolean configured() {
        return validCredentials()
                && ALLOWED_PAY_URLS.contains(payUrl)
                && validRedirect(returnUrl) && validRedirect(frontendUrl);
    }
    private boolean validCredentials() {
        return tmnCode != null && tmnCode.matches("[A-Za-z0-9]{8}") && secret != null && !secret.isBlank();
    }
    private static boolean validRedirect(String value) {
        try {
            var uri = java.net.URI.create(value);
            if (uri.getHost() == null || uri.getUserInfo() != null || uri.getFragment() != null) return false;
            return "https".equalsIgnoreCase(uri.getScheme()) || ("http".equalsIgnoreCase(uri.getScheme())
                    && java.util.Set.of("localhost", "127.0.0.1", "[::1]").contains(uri.getHost().toLowerCase(java.util.Locale.ROOT)));
        } catch (RuntimeException invalid) { return false; }
    }
    private void checkConfigured() {
        if (!configured())
            throw new PaymentException("VNPAY_NOT_CONFIGURED", "Set VNPAY_TMN_CODE and VNPAY_HASH_SECRET; check Sandbox pay/return/frontend URLs");
    }
}
