package com.citicore.account.entity;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "fee_schedules",
        indexes = {
                @Index(name = "idx_fee_schedule_code", columnList = "code"),
                @Index(name = "idx_fee_schedule_tier", columnList = "accountTierId"),
                @Index(name = "idx_fee_schedule_active", columnList = "isActive"),
                @Index(name = "idx_fee_schedule_effective", columnList = "effectiveFrom, effectiveTo")
        })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder(toBuilder = true)
public class FeeSchedule {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "code", unique = true, nullable = false, length = 30)
    private String code;

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "account_tier_id", nullable = false)
    private AccountTier accountTier;

    @Enumerated(EnumType.STRING)
    @Column(name = "fee_type", nullable = false)
    private FeeType feeType;

    @Enumerated(EnumType.STRING)
    @Column(name = "calculation_type", nullable = false)
    private CalculationType calculationType;

    @Column(name = "fixed_amount", precision = 15, scale = 2)
    private BigDecimal fixedAmount;

    @Column(name = "percentage_rate", precision = 5, scale = 4)
    private BigDecimal percentageRate;

    @Column(name = "min_fee", precision = 15, scale = 2)
    private BigDecimal minFee;

    @Column(name = "max_fee", precision = 15, scale = 2)
    private BigDecimal maxFee;

    @Column(name = "currency", length = 3)
    @Builder.Default
    private String currency = "INR";

    @Column(name = "effective_from", nullable = false)
    private LocalDate effectiveFrom;

    @Column(name = "effective_to")
    private LocalDate effectiveTo;

    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private Boolean isActive = true;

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
    }

    public boolean isEffectiveOn(LocalDate date) {
        return this.isActive &&
                (this.effectiveFrom == null || !this.effectiveFrom.isAfter(date)) &&
                (this.effectiveTo == null || !this.effectiveTo.isBefore(date));
    }

    public BigDecimal calculateFee(BigDecimal transactionAmount) {
        if (!isEffectiveOn(LocalDate.now())) {
            return BigDecimal.ZERO;
        }

        BigDecimal fee = BigDecimal.ZERO;

        switch (calculationType) {
            case FIXED:
                fee = fixedAmount != null ? fixedAmount : BigDecimal.ZERO;
                break;
            case PERCENTAGE:
                if (percentageRate != null && transactionAmount != null) {
                    fee = transactionAmount.multiply(percentageRate).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
                }
                break;
            case FIXED_PLUS_PERCENTAGE:
                BigDecimal fixed = fixedAmount != null ? fixedAmount : BigDecimal.ZERO;
                BigDecimal percentage = BigDecimal.ZERO;
                if (percentageRate != null && transactionAmount != null) {
                    percentage = transactionAmount.multiply(percentageRate).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
                }
                fee = fixed.add(percentage);
                break;
        }

        // Apply min/max limits
        if (minFee != null && fee.compareTo(minFee) < 0) {
            fee = minFee;
        }
        if (maxFee != null && fee.compareTo(maxFee) > 0) {
            fee = maxFee;
        }

        return fee;
    }

    public enum FeeType {
        TRANSFER_FEE,
        WITHDRAWAL_FEE,
        DEPOSIT_FEE,
        MAINTENANCE_FEE,
        CLOSURE_FEE,
        STATEMENT_FEE,
        OVERDRAFT_FEE,
        PENALTY_FEE
    }

    public enum CalculationType {
        FIXED,
        PERCENTAGE,
        FIXED_PLUS_PERCENTAGE
    }
}