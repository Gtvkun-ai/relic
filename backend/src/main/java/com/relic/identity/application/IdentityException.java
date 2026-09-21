package com.relic.identity.application;

/** Lỗi nghiệp vụ Identity có thể map ổn định ra HTTP mà không lộ implementation detail. */
public class IdentityException extends RuntimeException {

    public enum Reason {
        EMAIL_ALREADY_EXISTS,
        ACCOUNT_NOT_FOUND
    }

    private final Reason reason;

    private IdentityException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public static IdentityException emailAlreadyExists() {
        return new IdentityException(Reason.EMAIL_ALREADY_EXISTS, "Email is already registered");
    }

    public static IdentityException accountNotFound() {
        return new IdentityException(Reason.ACCOUNT_NOT_FOUND, "Account not found");
    }

    public Reason getReason() {
        return reason;
    }
}
