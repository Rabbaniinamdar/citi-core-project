package com.citicore.account.entity;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "account_holds",
        indexes = {
                @Index(name = "idx_hold_account", columnList = "account_number"),
                @Index(name = "idx_hold_status", columnList = "status"),
                @Index(name = "idx_hold_expiry", columnList = "expiry_timestamp"),
                @Index(name = "idx_hold_business_ref", columnList = "business_transaction_ref")
        })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AccountHold {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "account_number", nullable = false, length = 20)
    private String accountNumber;

    @Column(name = "business_transaction_ref", nullable = false, length = 100)
    private String businessTransactionRef;

    @Column(name = "idempotency_ref", unique = true, nullable = false, length = 150)
    private String idempotencyRef;

    @Column(name = "amount", nullable = false, precision = 15, scale = 2)
    private BigDecimal amount;

    @Column(name = "remaining_amount", nullable = false, precision = 15, scale = 2)
    private BigDecimal remainingAmount;

    @Column(name = "currency", length = 3, nullable = false)
    @Builder.Default
    private String currency = "INR";

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    @Builder.Default
    private HoldStatus status = HoldStatus.ACTIVE;

    @Column(name = "purpose", length = 200)
    private String purpose;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @Column(name = "expiry_timestamp")
    private LocalDateTime expiryTimestamp;

    @Column(name = "captured_at")
    private LocalDateTime capturedAt;

    @Column(name = "released_at")
    private LocalDateTime releasedAt;

    @Version
    private Long version;

    @PrePersist
    public void onCreate() {
        this.createdAt = LocalDateTime.now();
        this.updatedAt = LocalDateTime.now();
    }

    @PreUpdate
    public void onUpdate() {
        this.updatedAt = LocalDateTime.now();
    }

    public enum HoldStatus {
        ACTIVE,
        CAPTURED,
        RELEASED,
        EXPIRED,
        PARTIALLY_CAPTURED
    }

    public boolean isActive() {
        return status == HoldStatus.ACTIVE;
    }

    public boolean isCaptured() {
        return status == HoldStatus.CAPTURED;
    }

    public boolean isReleased() {
        return status == HoldStatus.RELEASED;
    }

    public boolean isExpired() {
        return status == HoldStatus.EXPIRED;
    }

    public boolean canBeCaptured() {
        return status == HoldStatus.ACTIVE && remainingAmount.compareTo(BigDecimal.ZERO) > 0;
    }

    public boolean canBeReleased() {
        return (status == HoldStatus.ACTIVE || status == HoldStatus.PARTIALLY_CAPTURED)
                && remainingAmount.compareTo(BigDecimal.ZERO) > 0;
    }
}