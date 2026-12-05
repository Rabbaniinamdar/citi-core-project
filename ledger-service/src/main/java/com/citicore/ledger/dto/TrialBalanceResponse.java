package com.citicore.ledger.dto;

import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TrialBalanceResponse {

    private LocalDate asOfDate;
    private String currency;
    private List<TrialBalanceLineResponse> lines;
    private BigDecimal totalDebits;
    private BigDecimal totalCredits;
    private BigDecimal difference;
    private boolean balanced;
    private LocalDateTime generatedAt;
}