package com.citicore.account.dto;

import jakarta.validation.constraints.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class HoldRequest {

    @NotBlank(message = "Account number is required")
    @Size(max = 20, message = "Account number must not exceed 20 characters")
    private String accountNumber;

    @NotBlank(message = "Business transaction reference is required")
    @Size(max = 100, message = "Business transaction reference must not exceed 100 characters")
    private String businessTransactionRef;

    @NotBlank(message = "Idempotency reference is required")
    @Size(max = 150, message = "Idempotency reference must not exceed 150 characters")
    private String idempotencyRef;

    @NotNull(message = "Amount is required")
    @DecimalMin(value = "0.01", message = "Amount must be greater than zero")
    @Digits(integer = 15, fraction = 2, message = "Amount must have at most 15 integer digits and 2 decimal places")
    private BigDecimal amount;

    @Size(min = 3, max = 3, message = "Currency must be 3 characters (ISO 4217)")
    @Builder.Default
    private String currency = "INR";

    private String purpose;

    private LocalDateTime expiryTimestamp;
}