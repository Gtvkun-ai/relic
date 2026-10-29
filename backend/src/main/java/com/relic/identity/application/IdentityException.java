package com.relic.identity.application;

/** Lỗi nghiệp vụ Identity có thể map ổn định ra HTTP mà không lộ implementation detail. */
public class IdentityException extends RuntimeException {

    public enum Reason {
        EMAIL_ALREADY_EXISTS,
        ACCOUNT_NOT_FOUND,
        GOOGLE_EMAIL_ALREADY_REGISTERED,
        GOOGLE_ALREADY_LINKED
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

    public static IdentityException googleEmailAlreadyRegistered() {
        return new IdentityException(Reason.GOOGLE_EMAIL_ALREADY_REGISTERED,
                "Email already registered. Log in with your password and link Google first.");
    }

    public static IdentityException googleAlreadyLinked() {
        return new IdentityException(Reason.GOOGLE_ALREADY_LINKED,
                "This account or Google identity is already linked.");
    }

    public Reason getReason() {
        return reason;
    }
}
