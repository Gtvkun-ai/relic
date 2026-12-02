package com.relic.payment.domain;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "vnpay_payments")
public class VnpayPayment {
    public enum Status { PENDING, SUCCEEDED, FAILED }
    @Id private UUID id;
    @Column(name = "order_id", nullable = false, unique = true) private UUID orderId;
    @Column(name = "owner_id", nullable = false) private UUID ownerId;
    @Column(name = "txn_ref", nullable = false, unique = true) private String txnRef;
    @Column(name = "amount_vnd", nullable = false) private long amountVnd;
    @Enumerated(EnumType.STRING) @Column(nullable = false) private Status status;
    @Column(name = "provider_transaction_no") private String providerTransactionNo;
    @Column(name = "response_code") private String responseCode;
    @Column(name = "created_at", nullable = false) private Instant createdAt;
    @Column(name = "next_check_at") private Instant nextCheckAt;
    @Column(name = "settled_at") private Instant settledAt;
    protected VnpayPayment() { }
    public static VnpayPayment create(UUID orderId, UUID ownerId, String txnRef, long amountVnd) {
        return create(orderId, ownerId, txnRef, amountVnd, Instant.now());
    }
    public static VnpayPayment create(UUID orderId, UUID ownerId, String txnRef, long amountVnd, Instant createdAt) {
        var payment = new VnpayPayment();
        payment.id = UUID.randomUUID(); payment.orderId = orderId; payment.ownerId = ownerId;
        payment.txnRef = txnRef; payment.amountVnd = amountVnd;
        payment.status = Status.PENDING; payment.createdAt = createdAt;
        return payment;
    }
    public void settle(boolean succeeded, String transactionNo, String responseCode) {
        if (status != Status.PENDING) throw new IllegalStateException("Payment already settled");
        status = succeeded ? Status.SUCCEEDED : Status.FAILED;
        this.providerTransactionNo = transactionNo;
        this.responseCode = responseCode;
        this.settledAt = Instant.now();
    }
    public UUID getOrderId() { return orderId; }
    public UUID getOwnerId() { return ownerId; }
    public String getTxnRef() { return txnRef; }
    public long getAmountVnd() { return amountVnd; }
    public Status getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getNextCheckAt() { return nextCheckAt; }
    public Instant getSettledAt() { return settledAt; }
    public String getProviderTransactionNo() { return providerTransactionNo; }
    public String getResponseCode() { return responseCode; }
}
