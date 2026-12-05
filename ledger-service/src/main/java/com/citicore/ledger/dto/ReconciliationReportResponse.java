package com.citicore.ledger.dto;

import lombok.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReconciliationReportResponse {

    private String runId;
    private LocalDateTime startedAt;
    private LocalDateTime completedAt;
    private LocalDate accountingCutoff;
    private int accountsChecked;
    private int accountsMatched;
    private int accountsMismatched;
    private List<ReconciliationDiscrepancyResponse> discrepancies;
    private ReconciliationStatus status;
    private String failureReason;
}