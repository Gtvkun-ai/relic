package com.relic.identity.domain;

/** Trạng thái vòng đời tài khoản; tách khỏi role để tránh trộn authorization với account lifecycle. */
public enum AccountStatus {
    ACTIVE,
    DISABLED,
    SUSPENDED
}
