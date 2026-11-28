package com.relic.payment;

import com.relic.identity.IdentityContext;
import com.relic.ordering.OrderPayments;
import com.relic.payment.application.PaymentException;
import com.relic.payment.application.VnpayPaymentService;
import com.relic.payment.application.VnpaySigner;
import com.relic.payment.domain.VnpayPayment;
import com.relic.payment.infrastructure.VnpayPaymentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class VnpayPaymentServiceTest {
    private static final String MERCHANT = "TEST0001", SECRET = "test-only-hash-secret";
    private final VnpayPaymentRepository repository = mock(VnpayPaymentRepository.class);
    private final OrderPayments ordering = mock(OrderPayments.class);
    private final IdentityContext identity = mock(IdentityContext.class);
    private final VnpaySigner signer = new VnpaySigner();
    private VnpayPaymentService service;
    private final UUID orderId = UUID.randomUUID(), ownerId = UUID.randomUUID();
    private final String reference = "0123456789abcdef0123456789abcdef";

    @BeforeEach void setup() {
        service = new VnpayPaymentService(repository, ordering, identity, signer,
                MERCHANT, SECRET, "https://sandbox.vnpayment.vn/paymentv2/vpcpay.html",
                "http://localhost:8080/api/v1/payments/vnpay/return", "http://localhost:5173/");
    }
    private Map<String, String> callback(long amount, String responseCode, String transactionStatus) {
        var params = new HashMap<>(Map.of(
                "vnp_TxnRef", reference, "vnp_TmnCode", MERCHANT,
                "vnp_Amount", String.valueOf(amount), "vnp_ResponseCode", responseCode,
                "vnp_TransactionStatus", transactionStatus, "vnp_TransactionNo", "12345678"));
        params.put("vnp_SecureHash", signer.sign(params, SECRET));
        return params;
    }
    private VnpayPayment pending() { return VnpayPayment.create(orderId, ownerId, reference, 125); }

    @Test void startUsesOrderPriceNotClientAmountAndBuildsSignedUrl() {
        when(identity.requireCurrentActor()).thenReturn(new IdentityContext.Actor(ownerId, "buyer@example.com", Set.of(IdentityContext.Role.CUSTOMER)));
        when(ordering.beginOnlinePayment(orderId, ownerId)).thenReturn(new OrderPayments.PayableOrder(orderId, ownerId, new BigDecimal("125.00"), "VND"));
        var result = service.start(orderId, "127.0.0.1");
        assertThat(result.status()).isEqualTo("PENDING");
        var uri = URI.create(result.paymentUrl());
        var params = new HashMap<String, String>();
        for (String part : uri.getRawQuery().split("&")) {
            var pair = part.split("=", 2);
            params.put(URLDecoder.decode(pair[0], StandardCharsets.UTF_8), URLDecoder.decode(pair[1], StandardCharsets.UTF_8));
        }
        assertThat(params.get("vnp_Amount")).isEqualTo("12500");
        assertThat(params.get("vnp_Version")).isEqualTo("2.1.0");
        assertThat(signer.verify(params, SECRET)).isTrue();
        verify(repository).saveAndFlush(any(VnpayPayment.class));
    }

    @Test void signedSuccessCommitsExactlyOnceEvenWhenIpnRepeats() {
        var payment = pending();
        when(repository.findLockedByTxnRef(reference)).thenReturn(Optional.of(payment));
        var params = callback(12500, "00", "00");
        assertThat(service.processIpn(params).RspCode()).isEqualTo("00");
        assertThat(payment.getStatus()).isEqualTo(VnpayPayment.Status.SUCCEEDED);
        assertThat(service.processIpn(params).RspCode()).isEqualTo("02");
        verify(ordering, times(1)).settleOnlinePayment(orderId, true);
    }

    @Test void signedFailureReleasesReservation() {
        var payment = pending();
        when(repository.findLockedByTxnRef(reference)).thenReturn(Optional.of(payment));
        assertThat(service.processIpn(callback(12500, "24", "02")).RspCode()).isEqualTo("00");
        assertThat(payment.getStatus()).isEqualTo(VnpayPayment.Status.FAILED);
        verify(ordering).settleOnlinePayment(orderId, false);
    }

    @Test void tamperedHashCannotChangeState() {
        var request = callback(12500, "00", "00");
        request.put("vnp_Amount", "99900");
        assertThat(service.processIpn(request).RspCode()).isEqualTo("97");
        verifyNoInteractions(repository, ordering);
    }

    @Test void wrongSignedAmountCannotChangeState() {
        when(repository.findLockedByTxnRef(reference)).thenReturn(Optional.of(pending()));
        assertThat(service.processIpn(callback(99900, "00", "00")).RspCode()).isEqualTo("04");
        verifyNoInteractions(ordering);
    }

    @Test void browserReturnCanNeverSettlePayment() {
        var returnData = callback(12500, "00", "00");
        assertThat(service.inspectReturn(returnData).validSignature()).isTrue();
        verifyNoInteractions(repository, ordering);
    }

    @Test void ambiguousIpnNeverReleasesStock() {
        var payment=pending(); when(repository.findLockedByTxnRef(reference)).thenReturn(Optional.of(payment));
        for (String status : java.util.List.of("01","04","07"))
            assertThat(service.processIpn(callback(12500,"24",status)).RspCode()).isEqualTo("99");
        assertThat(payment.getStatus()).isEqualTo(VnpayPayment.Status.PENDING); verifyNoInteractions(ordering);
    }
    @Test void reconciledAndIpnShareOneSettlement() {
        var payment=pending(); when(repository.findLockedByTxnRef(reference)).thenReturn(Optional.of(payment));
        assertThat(service.settleReconciled(reference,125,true,"12345678")).isTrue();
        assertThat(service.processIpn(callback(12500,"00","00")).RspCode()).isEqualTo("02");
        verify(ordering,times(1)).settleOnlinePayment(orderId,true);
    }
    @Test void invalidPayHostIsRejectedBeforeOrderMutation() {
        service = new VnpayPaymentService(repository,ordering,identity,signer,MERCHANT,SECRET,
                "https://untrusted.invalid/paymentv2/vpcpay.html","http://localhost/return","http://localhost/");
        assertThat(service.configured()).isFalse();
        assertThatThrownBy(() -> service.start(orderId,"127.0.0.1")).isInstanceOf(PaymentException.class);
        verifyNoInteractions(repository,ordering);
    }
    @Test void requiresCredentialsBeforeReservingOrder() {
        service = new VnpayPaymentService(repository, ordering, identity, signer,
                "", "", "https://sandbox.vnpayment.vn/paymentv2/vpcpay.html", "http://localhost/return", "http://localhost/");
        assertThatThrownBy(() -> service.start(orderId, "127.0.0.1"))
                .isInstanceOf(PaymentException.class).hasMessageContaining("VNPAY_TMN_CODE");
        verifyNoInteractions(repository, ordering);
    }
}
