package com.citicore.account.entity;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "account_tiers",
        indexes = {
                @Index(name = "idx_account_tier_code", columnList = "code"),
                @Index(name = "idx_account_tier_type", columnList = "accountType"),
                @Index(name = "idx_account_tier_active", columnList = "isActive"),
                @Index(name = "idx_account_tier_effective", columnList = "effectiveFrom, effectiveTo")
        })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AccountTier {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "code", unique = true, nullable = false, length = 20)
    private String code;

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(name = "account_type", nullable = false)
    private AccountType accountType;

    @Column(name = "min_balance", precision = 15, scale = 2)
    private BigDecimal minBalance;

    @Column(name = "min_opening_deposit", precision = 15, scale = 2)
    private BigDecimal minOpeningDeposit;

    @Column(name = "annual_interest_rate", precision = 5, scale = 4)
    private BigDecimal annualInterestRate;

    @Column(name = "effective_from", nullable = false)
    private LocalDate effectiveFrom;

    @Column(name = "effective_to")
    private LocalDate effectiveTo;

    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private Boolean isActive = true;

    @Column(name = "version", nullable = false)
    @Builder.Default
    private Integer version = 1;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @PrePersist
    public void onCreate() {
        this.createdAt = LocalDateTime.now();
        this.updatedAt = LocalDateTime.now();
    }

    @PreUpdate
    public void onUpdate() {
        this.updatedAt = LocalDateTime.now();
        this.version = this.version + 1;
    }

    public boolean isEffectiveOn(LocalDate date) {
        return this.isActive &&
                (this.effectiveFrom == null || !this.effectiveFrom.isAfter(date)) &&
                (this.effectiveTo == null || !this.effectiveTo.isBefore(date));
    }
}