package com.citicore.account.dto;

import com.citicore.account.entity.FeeSchedule;
import com.citicore.account.entity.AccountTier;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FeeScheduleResponse {

    private Long id;
    private String code;
    private String name;
    private String description;
    private AccountTierResponse tier;
    private FeeSchedule.FeeType feeType;
    private FeeSchedule.CalculationType calculationType;
    private BigDecimal fixedAmount;
    private BigDecimal percentageRate;
    private BigDecimal minFee;
    private BigDecimal maxFee;
    private String currency;
    private LocalDate effectiveFrom;
    private LocalDate effectiveTo;
    private Boolean isActive;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    public static FeeScheduleResponse from(FeeSchedule fee) {
        return FeeScheduleResponse.builder()
                .id(fee.getId())
                .code(fee.getCode())
                .name(fee.getName())
                .description(fee.getDescription())
                .tier(fee.getAccountTier() != null ? AccountTierResponse.from(fee.getAccountTier()) : null)
                .feeType(fee.getFeeType())
                .calculationType(fee.getCalculationType())
                .fixedAmount(fee.getFixedAmount())
                .percentageRate(fee.getPercentageRate())
                .minFee(fee.getMinFee())
                .maxFee(fee.getMaxFee())
                .currency(fee.getCurrency())
                .effectiveFrom(fee.getEffectiveFrom())
                .effectiveTo(fee.getEffectiveTo())
                .isActive(fee.getIsActive())
                .createdAt(fee.getCreatedAt())
                .updatedAt(fee.getUpdatedAt())
                .build();
    }
}