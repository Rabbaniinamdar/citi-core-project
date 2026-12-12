package com.citicore.ledger.dto;

import jakarta.validation.constraints.*;
import lombok.*;
import java.time.LocalDate;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class JournalEntryRequest {

    @NotBlank(message = "Transaction reference is required")
    @Size(max = 100, message = "Transaction reference must not exceed 100 characters")
    private String txnRef;

    @NotBlank(message = "Posting identity is required")
    @Size(max = 150, message = "Posting identity must not exceed 150 characters")
    private String postingIdentity;

    @NotBlank(message = "Event type is required")
    @Size(max = 50, message = "Event type must not exceed 50 characters")
    private String eventType;

    @NotNull(message = "Accounting date is required")
    private LocalDate accountingDate;

    @NotBlank(message = "Currency is required")
    @Size(min = 3, max = 3, message = "Currency must be 3 characters (ISO 4217)")
    @Builder.Default
    private String currency = "INR";

    private String description;

    private String originalJournalRef;

    private String correlationId;

    @NotBlank(message = "Source service is required")
    @Size(max = 50, message = "Source service must not exceed 50 characters")
    private String sourceService;

    @NotNull(message = "At least two journal lines are required")
    @Size(min = 2, message = "Journal entry must have at least 2 lines for double-entry")
    private List<JournalLineRequest> lines;
}