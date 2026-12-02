package com.relic.identity.domain;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Aggregate tài khoản của Identity.
 *
 * <p>Password chỉ tồn tại dưới dạng encoded hash. Domain không nhận/giữ raw password.</p>
 */
@Entity
@Table(name = "user_accounts")
public class UserAccount {

    @Id
    private UUID id;

    @Column(nullable = false, unique = true, length = 320)
    private String email;

    @Column(name = "password_hash", length = 255)
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private AccountStatus status;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "user_account_roles", joinColumns = @JoinColumn(name = "user_id"))
    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 32)
    private Set<UserRole> roles = new LinkedHashSet<>();

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected UserAccount() {
        // Dành cho JPA.
    }

    private UserAccount(UUID id, String email, String passwordHash, boolean googleOnly) {
        this.id = Objects.requireNonNull(id);
        this.email = normalizeEmail(email);
        this.passwordHash = googleOnly ? null : requireText(passwordHash, "passwordHash");
        this.status = AccountStatus.ACTIVE;
        this.roles.add(UserRole.CUSTOMER);
    }

    public static UserAccount register(String email, String passwordHash) {
        return new UserAccount(UUID.randomUUID(), email, passwordHash, false);
    }

    /** Tài khoản Google-only không có mật khẩu nội bộ. */
    public static UserAccount registerGoogle(String email) {
        return new UserAccount(UUID.randomUUID(), email, null, true);
    }

    /** Chỉ application service/admin bootstrap nên dùng; không expose API tự nâng quyền. */
    public void grantRole(UserRole role) {
        roles.add(Objects.requireNonNull(role));
    }

    /** Gỡ vai trò phụ (ví dụ MERCHANT); luôn giữ CUSTOMER để tài khoản còn hợp lệ. */
    public void revokeRole(UserRole role) {
        Objects.requireNonNull(role);
        if (role == UserRole.CUSTOMER) {
            throw new IllegalArgumentException("Cannot revoke base CUSTOMER role");
        }
        roles.remove(role);
        if (!roles.contains(UserRole.CUSTOMER)) {
            roles.add(UserRole.CUSTOMER);
        }
    }

    public void disable() {
        status = AccountStatus.DISABLED;
    }

    public void suspend() {
        status = AccountStatus.SUSPENDED;
    }

    public void activate() {
        status = AccountStatus.ACTIVE;
    }

    public boolean isActive() {
        return status == AccountStatus.ACTIVE;
    }

    public static String normalizeEmail(String value) {
        return requireText(value, "email").toLowerCase(Locale.ROOT);
    }

    private static String requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " must not be blank");
        }
        return value.trim();
    }

    @PrePersist
    void onCreate() {
        var now = Instant.now();
        if (createdAt == null) {
            createdAt = now;
        }
        updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public AccountStatus getStatus() {
        return status;
    }

    public Set<UserRole> getRoles() {
        return Set.copyOf(roles);
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
