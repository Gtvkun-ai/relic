package com.relic.identity.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.Objects;

/** Google sub (không phải email) là khóa liên kết bất biến từ nhà cung cấp. */
@Entity
@Table(name = "google_identities")
public class GoogleIdentity {

    @Id
    @Column(name = "google_subject", length = 255)
    private String subject;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, unique = true)
    private UserAccount account;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected GoogleIdentity() { }

    public GoogleIdentity(String subject, UserAccount account) {
        this.subject = Objects.requireNonNull(subject);
        this.account = Objects.requireNonNull(account);
        this.createdAt = Instant.now();
    }

    public UserAccount getAccount() { return account; }
}
