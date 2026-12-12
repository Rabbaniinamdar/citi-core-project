package com.citicore.ledger.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(name = "ledger_accounts",
        indexes = {
                @Index(name = "idx_ledger_account_category", columnList = "category"),
                @Index(name = "idx_ledger_account_parent", columnList = "parent_code"),
                @Index(name = "idx_ledger_account_active", columnList = "is_active")
        })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class LedgerAccount {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "code", unique = true, nullable = false, length = 50)
    private String code;

    @Column(name = "name", nullable = false, length = 200)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "category", nullable = false)
    private AccountCategory category;

    @Enumerated(EnumType.STRING)
    @Column(name = "normal_balance_side", nullable = false)
    private NormalBalanceSide normalBalanceSide;

    @Column(name = "currency", nullable = false, length = 3)
    @Builder.Default
    private String currency = "INR";

    @Column(name = "parent_code", length = 50)
    private String parentCode;

    @Column(name = "is_control_account", nullable = false)
    @Builder.Default
    private Boolean isControlAccount = false;

    @Column(name = "is_posting_eligible", nullable = false)
    @Builder.Default
    private Boolean isPostingEligible = true;

    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private Boolean isActive = true;

    @Column(name = "description", length = 500)
    private String description;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @Column(name = "created_by", length = 100)
    private String createdBy;

    public enum AccountCategory {
        ASSET, LIABILITY, EQUITY, INCOME, EXPENSE
    }

    public enum NormalBalanceSide {
        DEBIT, CREDIT
    }

    /**
     * Calculate the balance for this account based on its normal balance side.
     * For DEBIT normal: debits - credits
     * For CREDIT normal: credits - debits
     */
    public java.math.BigDecimal calculateBalance(java.math.BigDecimal totalDebits, java.math.BigDecimal totalCredits) {
        if (normalBalanceSide == NormalBalanceSide.DEBIT) {
            return totalDebits.subtract(totalCredits);
        } else {
            return totalCredits.subtract(totalDebits);
        }
    }
}