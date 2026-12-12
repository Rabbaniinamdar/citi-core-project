package com.citicore.account.dto;

import com.citicore.account.entity.FeeSchedule;
import jakarta.validation.constraints.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class FeeScheduleRequest {

    @NotBlank(message = "Fee schedule code is required")
    @Size(max = 30, message = "Code must not exceed 30 characters")
    private String code;

    @NotBlank(message = "Fee schedule name is required")
    @Size(max = 100, message = "Name must not exceed 100 characters")
    private String name;

    @Size(max = 500, message = "Description must not exceed 500 characters")
    private String description;

    private Long accountTierId;

    @NotNull(message = "Fee type is required")
    private FeeSchedule.FeeType feeType;

    @NotNull(message = "Calculation type is required")
    private FeeSchedule.CalculationType calculationType;

    @DecimalMin(value = "0.00", message = "Fixed amount cannot be negative")
    private BigDecimal fixedAmount;

    @DecimalMin(value = "0.0000", message = "Percentage rate cannot be negative")
    @DecimalMax(value = "100.0000", message = "Percentage rate cannot exceed 100%")
    private BigDecimal percentageRate;

    @DecimalMin(value = "0.00", message = "Minimum fee cannot be negative")
    private BigDecimal minFee;

    @DecimalMin(value = "0.00", message = "Maximum fee cannot be negative")
    private BigDecimal maxFee;

    @Size(min = 3, max = 3, message = "Currency must be 3 characters")
    @Builder.Default
    private String currency = "INR";

    @NotNull(message = "Effective from date is required")
    private LocalDate effectiveFrom;

    private LocalDate effectiveTo;

    @Builder.Default
    private Boolean isActive = true;

    public FeeSchedule toEntity() {
        FeeSchedule feeSchedule = FeeSchedule.builder()
                .code(this.code)
                .name(this.name)
                .description(this.description)
                .feeType(this.feeType)
                .calculationType(this.calculationType)
                .fixedAmount(this.fixedAmount)
                .percentageRate(this.percentageRate)
                .minFee(this.minFee)
                .maxFee(this.maxFee)
                .currency(this.currency)
                .effectiveFrom(this.effectiveFrom)
                .effectiveTo(this.effectiveTo)
                .isActive(this.isActive)
                .build();
        // accountTier must be set separately as it's a relationship
        return feeSchedule;
    }
}