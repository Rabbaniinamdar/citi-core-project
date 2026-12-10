package com.citicore.account.dto;

import com.citicore.account.entity.AccountHold;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class HoldResponse {

    private Long id;
    private String accountNumber;
    private String businessTransactionRef;
    private String idempotencyRef;
    private BigDecimal amount;
    private BigDecimal remainingAmount;
    private String currency;
    private AccountHold.HoldStatus status;
    private String purpose;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private LocalDateTime expiryTimestamp;
    private LocalDateTime capturedAt;
    private LocalDateTime releasedAt;

    public static HoldResponse from(AccountHold hold) {
        return HoldResponse.builder()
                .id(hold.getId())
                .accountNumber(hold.getAccountNumber())
                .businessTransactionRef(hold.getBusinessTransactionRef())
                .idempotencyRef(hold.getIdempotencyRef())
                .amount(hold.getAmount())
                .remainingAmount(hold.getRemainingAmount())
                .currency(hold.getCurrency())
                .status(hold.getStatus())
                .purpose(hold.getPurpose())
                .createdAt(hold.getCreatedAt())
                .updatedAt(hold.getUpdatedAt())
                .expiryTimestamp(hold.getExpiryTimestamp())
                .capturedAt(hold.getCapturedAt())
                .releasedAt(hold.getReleasedAt())
                .build();
    }
}