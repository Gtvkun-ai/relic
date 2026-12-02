package com.relic.payment.application;

import com.relic.payment.domain.VnpayPayment;
import com.relic.payment.infrastructure.VnpayPaymentRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import java.net.http.HttpClient;
import java.time.*;
import java.util.Map;
import org.slf4j.LoggerFactory;

@Component
class VnpayReconciliationJob {
    private static final org.slf4j.Logger log = LoggerFactory.getLogger(VnpayReconciliationJob.class);
    private final VnpayPaymentRepository payments;
    private final VnpayPaymentService service;
    private final VnpaySigner signer;
    private final RestClient client;
    private final String merchant, secret, ip;
    private final boolean enabled;
    private final java.util.concurrent.atomic.AtomicBoolean running = new java.util.concurrent.atomic.AtomicBoolean();
    private final java.util.concurrent.ExecutorService executor = java.util.concurrent.Executors.newSingleThreadExecutor();
    @jakarta.annotation.PreDestroy
    void stop() { executor.shutdownNow(); }
    VnpayReconciliationJob(VnpayPaymentRepository payments, VnpayPaymentService service, VnpaySigner signer,
            RestClient.Builder builder,
            @Value("${relic.payment.vnpay.reconcile-enabled:false}") boolean enabled,
            @Value("${relic.payment.vnpay.tmn-code:}") String merchant,
            @Value("${relic.payment.vnpay.hash-secret:}") String secret,
            @Value("${relic.payment.vnpay.query-ip:127.0.0.1}") String ip,
            @Value("${relic.payment.vnpay.pay-url:https://sandbox.vnpayment.vn/paymentv2/vpcpay.html}") String payUrl) {
        this.payments=payments; this.service=service; this.signer=signer;
        this.enabled=enabled; this.merchant=merchant; this.secret=secret; this.ip=ip;
        var factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).followRedirects(HttpClient.Redirect.NEVER).build());
        factory.setReadTimeout(Duration.ofSeconds(5));
        // Chỉ Sandbox; base-url QueryDR suy từ host của pay-url để khớp đúng cổng đang cấu hình
        // (vnpayment.vn hoặc vnpaytest.vn), không gửi secret/chữ ký tới URL tùy ý.
        String base = java.net.URI.create(payUrl).resolve("/").toString().replaceAll("/$", "");
        client=builder.clone().requestFactory(factory).baseUrl(base).build();
    }
    @Scheduled(fixedDelayString="${relic.payment.vnpay.reconcile-delay-ms:60000}")
    public void check() {
        if (!enabled || !service.configured() || !running.compareAndSet(false,true)) return;
        // Không làm nghẽn scheduler của Outbox và reservation expiry khi VNPay timeout.
        try { executor.execute(() -> { try { reconcile(); } finally { running.set(false); } }); }
        catch (java.util.concurrent.RejectedExecutionException shutdown) { running.set(false); }
    }
    private void reconcile() {
        var now = Instant.now();
        for (var p : payments.due(VnpayPayment.Status.PENDING, now.minusSeconds(900), now, PageRequest.of(0, 10))) {
            try {
                // Claim commit trước HTTP: không giữ DB lock/transaction trong lúc chờ VNPay.
                if (!service.claimReconciliation(p.getTxnRef(), Instant.now())) continue;
                var req=VnpayQueryContract.request(merchant,p.getTxnRef(),p.getCreatedAt(),Instant.now(),ip,secret,signer);
                Map<String,String> result=client.post().uri("/merchant_webapi/api/transaction").contentType(MediaType.APPLICATION_JSON).body(req).retrieve().body(new ParameterizedTypeReference<Map<String,String>>() {});
                var decision=VnpayQueryContract.decide(result,merchant,p.getTxnRef(),p.getAmountVnd(),true,secret,signer);
                if (decision != VnpayQueryContract.Decision.REVIEW)
                    service.settleReconciled(p.getTxnRef(),p.getAmountVnd(),decision==VnpayQueryContract.Decision.SUCCESS,result.get("vnp_TransactionNo"));
                else log.warn("VNPay reconciliation needs review: txnRef={}",p.getTxnRef());
            } catch (RuntimeException ex) {
                // Không log body/secret; lần sau thử lại sau 6 phút, không nhả kho tự động.
                log.warn("VNPay reconciliation unavailable: txnRef={}, type={}", p.getTxnRef(), ex.getClass().getSimpleName());
            }
        }
    }
}
