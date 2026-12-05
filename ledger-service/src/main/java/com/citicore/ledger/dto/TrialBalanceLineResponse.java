package com.citicore.ledger.dto;

import com.citicore.ledger.entity.LedgerAccount;
import lombok.*;

import java.math.BigDecimal;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TrialBalanceLineResponse {

    private String accountCode;
    private String accountName;
    private LedgerAccount.AccountCategory category;
    private LedgerAccount.NormalBalanceSide normalBalanceSide;
    private BigDecimal totalDebits;
    private BigDecimal totalCredits;
    private BigDecimal closingDebitBalance;
    private BigDecimal closingCreditBalance;
}