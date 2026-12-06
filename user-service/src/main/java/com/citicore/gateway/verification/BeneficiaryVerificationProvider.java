package com.citicore.gateway.verification;

import java.math.BigDecimal;

/**
 * Interface for beneficiary verification providers.
 * Supports penny drop and other verification methods.
 * Production implementations should integrate with real banking verification APIs.
 */
public interface BeneficiaryVerificationProvider {

    /**
     * Verify a beneficiary account using penny drop.
     *
     * @param accountNumber Beneficiary account number
     * @param ifscCode Beneficiary IFSC code
     * @param amount Verification amount (typically ₹1 for penny drop)
     * @return Verification result
     */
    VerificationResult verifyBeneficiary(String accountNumber, String ifscCode, BigDecimal amount);

    /**
     * Verify a beneficiary account without monetary transfer (name match only).
     *
     * @param accountNumber Beneficiary account number
     * @param ifscCode Beneficiary IFSC code
     * @param expectedName Expected beneficiary name
     * @return Verification result
     */
    VerificationResult verifyBeneficiaryNameMatch(String accountNumber, String ifscCode, String expectedName);

    /**
     * Get the provider name/identifier.
     */
    String getProviderName();
}