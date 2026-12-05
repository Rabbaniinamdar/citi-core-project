package com.citicore.ledger.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.*;
import java.math.BigDecimal;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class JournalLineRequest {

    @NotBlank(message = "Account code is required")
    private String accountCode;

    @NotNull(message = "Direction is required")
    private JournalLineDirection direction;

    @NotNull(message = "Amount is required")
    private BigDecimal amount;

    private String customerAccountNumber;

    private String description;

    public enum JournalLineDirection {
        DEBIT, CREDIT
    }
}