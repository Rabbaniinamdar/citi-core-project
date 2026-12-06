package com.citicore.gateway.verification;

import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Result of a beneficiary verification attempt.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VerificationResult {

    /**
     * Whether the verification was successful.
     */
    private boolean success;

    /**
     * Provider reference/transaction ID for the verification.
     */
    private String providerRef;

    /**
     * Verified beneficiary name (if available from provider).
     */
    private String verifiedName;

    /**
     * Verification amount (for penny drop).
     */
    private BigDecimal amount;

    /**
     * Timestamp of verification.
     */
    private LocalDateTime verifiedAt;

    /**
     * Failure reason if verification failed.
     */
    private String failureReason;

    /**
     * Error code if verification failed.
     */
    private String errorCode;

    /**
     * Raw provider response for audit.
     */
    private String rawResponse;

    public static VerificationResult success(String providerRef, String verifiedName, BigDecimal amount) {
        return VerificationResult.builder()
                .success(true)
                .providerRef(providerRef)
                .verifiedName(verifiedName)
                .amount(amount)
                .verifiedAt(LocalDateTime.now())
                .build();
    }

    public static VerificationResult failure(String failureReason, String errorCode) {
        return VerificationResult.builder()
                .success(false)
                .failureReason(failureReason)
                .errorCode(errorCode)
                .verifiedAt(LocalDateTime.now())
                .build();
    }
}