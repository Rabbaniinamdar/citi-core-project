package com.citicore.ledger.dto;

import lombok.*;

import java.math.BigDecimal;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReconciliationDiscrepancyResponse {
    private String accountNumber;
    private String discrepancyType;
    private BigDecimal expectedBalance;
    private BigDecimal actualBalance;
    private BigDecimal difference;
    private String description;
    private String relatedTxnRef;
}