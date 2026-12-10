package com.citicore.account.dto;

import com.citicore.account.entity.InterestAccrual;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class InterestAccrualResponse {

    private Long id;
    private String accountNumber;
    private LocalDate accrualDate;
    private BigDecimal eligibleBalance;
    private BigDecimal annualInterestRate;
    private Integer dayCountBasis;
    private BigDecimal accruedInterest;
    private InterestAccrual.AccrualStatus status;
    private Boolean capitalized;
    private String capitalizationRef;
    private LocalDateTime createdAt;
    private LocalDateTime capitalizedAt;

    public static InterestAccrualResponse from(com.citicore.account.entity.InterestAccrual accrual) {
        return InterestAccrualResponse.builder()
                .id(accrual.getId())
                .accountNumber(accrual.getAccountNumber())
                .accrualDate(accrual.getAccrualDate())
                .eligibleBalance(accrual.getEligibleBalance())
                .annualInterestRate(accrual.getAnnualInterestRate())
                .dayCountBasis(accrual.getDayCountBasis())
                .accruedInterest(accrual.getAccruedInterest())
                .status(accrual.getStatus())
                .capitalized(accrual.getCapitalized())
                .capitalizationRef(accrual.getCapitalizationRef())
                .createdAt(accrual.getCreatedAt())
                .capitalizedAt(accrual.getCapitalizedAt())
                .build();
    }
}