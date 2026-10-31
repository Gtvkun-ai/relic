package com.relic.payment.application;

public class PaymentException extends RuntimeException {
    private final String code;
    public PaymentException(String code, String detail) { super(detail); this.code = code; }
    public String code() { return code; }
}
