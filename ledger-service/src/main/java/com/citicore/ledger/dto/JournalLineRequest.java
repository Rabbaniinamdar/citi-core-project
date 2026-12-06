package com.citicore.ledger.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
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
    @DecimalMin(value = "0.0001", message = "Amount must be greater than zero")
    @Digits(integer = 15, fraction = 4, message = "Amount must have at most 15 integer digits and 4 decimal places")
    private BigDecimal amount;

    private String customerAccountNumber;

    private String description;

    public enum JournalLineDirection {
        DEBIT, CREDIT
    }
}