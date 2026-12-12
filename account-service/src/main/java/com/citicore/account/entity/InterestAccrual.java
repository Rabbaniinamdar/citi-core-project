package com.citicore.account.entity;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "interest_accruals",
        indexes = {
                @Index(name = "idx_interest_account", columnList = "account_number"),
                @Index(name = "idx_interest_date", columnList = "accrual_date"),
                @Index(name = "idx_interest_status", columnList = "status"),
                @Index(name = "idx_interest_capitalized", columnList = "capitalized")
        })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class InterestAccrual {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "account_number", nullable = false, length = 20)
    private String accountNumber;

    @Column(name = "accrual_date", nullable = false)
    private LocalDate accrualDate;

    @Column(name = "eligible_balance", nullable = false, precision = 15, scale = 2)
    private BigDecimal eligibleBalance;

    @Column(name = "annual_interest_rate", nullable = false, precision = 5, scale = 4)
    private BigDecimal annualInterestRate;

    @Column(name = "day_count_basis", nullable = false)
    @Builder.Default
    private Integer dayCountBasis = 365; // 365 or 366 for leap years

    @Column(name = "accrued_interest", nullable = false, precision = 15, scale = 4)
    private BigDecimal accruedInterest;

    @Column(name = "status", nullable = false)
    @Enumerated(EnumType.STRING)
    @Builder.Default
    private AccrualStatus status = AccrualStatus.ACCRUED;

    @Column(name = "capitalized", nullable = false)
    @Builder.Default
    private Boolean capitalized = false;

    @Column(name = "capitalization_ref")
    private String capitalizationRef;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "capitalized_at")
    private LocalDateTime capitalizedAt;

    @PrePersist
    public void onCreate() {
        this.createdAt = LocalDateTime.now();
    }

    public enum AccrualStatus {
        ACCRUED,
        CAPITALIZED,
        REVERSED
    }

    public boolean isAccrued() {
        return status == AccrualStatus.ACCRUED;
    }

    public boolean isCapitalized() {
        return capitalized || status == AccrualStatus.CAPITALIZED;
    }
}