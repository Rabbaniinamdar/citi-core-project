package com.citicore.account.dto;

import com.citicore.account.entity.AccountTier;
import com.citicore.account.entity.AccountType;
import jakarta.validation.constraints.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AccountTierRequest {

    @NotBlank(message = "Tier code is required")
    @Size(max = 20, message = "Code must not exceed 20 characters")
    private String code;

    @NotBlank(message = "Tier name is required")
    @Size(max = 100, message = "Name must not exceed 100 characters")
    private String name;

    @Size(max = 500, message = "Description must not exceed 500 characters")
    private String description;

    @NotNull(message = "Account type is required")
    private AccountType accountType;

    @DecimalMin(value = "0.00", message = "Minimum balance cannot be negative")
    private BigDecimal minBalance;

    @DecimalMin(value = "0.00", message = "Minimum opening deposit cannot be negative")
    private BigDecimal minOpeningDeposit;

    @DecimalMin(value = "0.0000", message = "Annual interest rate cannot be negative")
    @DecimalMax(value = "100.0000", message = "Annual interest rate cannot exceed 100%")
    private BigDecimal annualInterestRate;

    @NotNull(message = "Effective from date is required")
    private LocalDate effectiveFrom;

    private LocalDate effectiveTo;

    @Builder.Default
    private Boolean isActive = true;

    public AccountTier toEntity() {
        return AccountTier.builder()
                .code(this.code)
                .name(this.name)
                .description(this.description)
                .accountType(this.accountType)
                .minBalance(this.minBalance)
                .minOpeningDeposit(this.minOpeningDeposit)
                .annualInterestRate(this.annualInterestRate)
                .effectiveFrom(this.effectiveFrom)
                .effectiveTo(this.effectiveTo)
                .isActive(this.isActive)
                .build();
    }
}