package com.citicore.ledger.dto;

import com.citicore.ledger.entity.JournalEntry;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class JournalEntryResponse {

    private Long id;
    private String journalRef;
    private String txnRef;
    private String postingIdentity;
    private String eventType;
    private JournalEntry.JournalStatus status;
    private LocalDate accountingDate;
    private String currency;
    private String description;
    private String originalJournalRef;
    private String correlationId;
    private String sourceService;
    private LocalDateTime createdAt;
    private LocalDateTime postedAt;
    private String postedBy;
    private List<JournalLineResponse> lines;
    private BigDecimal totalDebits;
    private BigDecimal totalCredits;
    private boolean balanced;
}