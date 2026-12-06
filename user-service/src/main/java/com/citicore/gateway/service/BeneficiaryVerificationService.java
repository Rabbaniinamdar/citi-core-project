package com.citicore.gateway.service;

import com.citicore.gateway.dto.BeneficiaryResponse;
import com.citicore.gateway.entity.Beneficiary;
import com.citicore.gateway.exception.BeneficiaryNotFoundException;
import com.citicore.gateway.verification.BeneficiaryVerificationProvider;
import com.citicore.gateway.verification.VerificationResult;
import com.citicore.gateway.repository.BeneficiaryRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
@Slf4j
public class BeneficiaryVerificationService {

    private final BeneficiaryRepository beneficiaryRepository;
    private final BeneficiaryVerificationProvider verificationProvider;

    /**
     * Initiate penny drop verification for a beneficiary.
     *
     * Flow:
     * 1. Verify ownership and beneficiary exists
     * 2. Check current verification status
     * 3. Update status to VERIFICATION_IN_PROGRESS
     * 4. Call verification provider
     * 5. Update status based on result
     * 6. Return result
     */
    @Transactional
    public VerificationResult verifyBeneficiary(Long beneficiaryId, Long authUserId) {
        log.info("Starting beneficiary verification: beneficiaryId={}, userId={}", beneficiaryId, authUserId);

        Beneficiary beneficiary = beneficiaryRepository.findByIdAndAuthUserId(beneficiaryId, authUserId)
                .orElseThrow(() -> new BeneficiaryNotFoundException(
                        "Beneficiary not found: " + beneficiaryId));

        // Check if already verified
        if (beneficiary.getVerificationStatus() == Beneficiary.VerificationStatus.VERIFIED) {
            log.info("Beneficiary already verified: id={}", beneficiaryId);
            return VerificationResult.success(
                    beneficiary.getVerificationProviderRef(),
                    beneficiary.getBeneficiaryName(),
                    BigDecimal.ONE
            );
        }

        // Check if verification already in progress
        if (beneficiary.getVerificationStatus() == Beneficiary.VerificationStatus.VERIFICATION_IN_PROGRESS) {
            log.warn("Verification already in progress: id={}", beneficiaryId);
            return VerificationResult.failure(
                    "Verification already in progress",
                    "VERIFICATION_IN_PROGRESS");
        }

        // Update status to IN_PROGRESS
        beneficiary.setVerificationStatus(Beneficiary.VerificationStatus.VERIFICATION_IN_PROGRESS);
        beneficiaryRepository.save(beneficiary);

        try {
            // Call verification provider (penny drop)
            BigDecimal verificationAmount = new BigDecimal("1.00");
            VerificationResult result = verificationProvider.verifyBeneficiary(
                    beneficiary.getAccountNumber(),
                    beneficiary.getIfscCode(),
                    verificationAmount
            );

            // Update beneficiary based on result
            if (result.isSuccess()) {
                beneficiary.setVerificationStatus(Beneficiary.VerificationStatus.VERIFIED);
                beneficiary.setVerificationProviderRef(result.getProviderRef());
                beneficiary.setVerificationTimestamp(LocalDateTime.now());
                beneficiary.setVerificationFailureReason(null);

                // Update beneficiary name if provided by provider
                if (result.getVerifiedName() != null && !result.getVerifiedName().isBlank()) {
                    beneficiary.setBeneficiaryName(result.getVerifiedName());
                }
            } else {
                beneficiary.setVerificationStatus(Beneficiary.VerificationStatus.VERIFICATION_FAILED);
                beneficiary.setVerificationFailureReason(result.getFailureReason());
                beneficiary.setVerificationTimestamp(LocalDateTime.now());
            }

            beneficiaryRepository.save(beneficiary);

            log.info("Beneficiary verification completed: id={}, success={}",
                    beneficiaryId, result.isSuccess());

            return result;

        } catch (Exception e) {
            log.error("Verification failed with exception: id={}", beneficiaryId, e);

            // Update status to failed
            beneficiary.setVerificationStatus(Beneficiary.VerificationStatus.VERIFICATION_FAILED);
            beneficiary.setVerificationFailureReason("Provider error: " + e.getMessage());
            beneficiary.setVerificationTimestamp(LocalDateTime.now());
            beneficiaryRepository.save(beneficiary);

            return VerificationResult.failure(
                    "Verification service error: " + e.getMessage(),
                    "PROVIDER_ERROR");
        }
    }

    /**
     * Verify beneficiary name match (without monetary transfer).
     */
    @Transactional
    public VerificationResult verifyBeneficiaryNameMatch(Long beneficiaryId, Long authUserId, String expectedName) {
        log.info("Starting beneficiary name match verification: beneficiaryId={}, userId={}", beneficiaryId, authUserId);

        Beneficiary beneficiary = beneficiaryRepository.findByIdAndAuthUserId(beneficiaryId, authUserId)
                .orElseThrow(() -> new BeneficiaryNotFoundException(
                        "Beneficiary not found: " + beneficiaryId));

        if (beneficiary.getVerificationStatus() == Beneficiary.VerificationStatus.VERIFIED) {
            return VerificationResult.success(
                    beneficiary.getVerificationProviderRef(),
                    beneficiary.getBeneficiaryName(),
                    BigDecimal.ZERO
            );
        }

        beneficiary.setVerificationStatus(Beneficiary.VerificationStatus.VERIFICATION_IN_PROGRESS);
        beneficiaryRepository.save(beneficiary);

        try {
            VerificationResult result = verificationProvider.verifyBeneficiaryNameMatch(
                    beneficiary.getAccountNumber(),
                    beneficiary.getIfscCode(),
                    expectedName
            );

            if (result.isSuccess()) {
                beneficiary.setVerificationStatus(Beneficiary.VerificationStatus.VERIFIED);
                beneficiary.setVerificationProviderRef(result.getProviderRef());
                beneficiary.setVerificationTimestamp(LocalDateTime.now());
                beneficiary.setVerificationFailureReason(null);
            } else {
                beneficiary.setVerificationStatus(Beneficiary.VerificationStatus.VERIFICATION_FAILED);
                beneficiary.setVerificationFailureReason(result.getFailureReason());
                beneficiary.setVerificationTimestamp(LocalDateTime.now());
            }

            beneficiaryRepository.save(beneficiary);
            return result;

        } catch (Exception e) {
            log.error("Name match verification failed with exception: id={}", beneficiaryId, e);

            beneficiary.setVerificationStatus(Beneficiary.VerificationStatus.VERIFICATION_FAILED);
            beneficiary.setVerificationFailureReason("Provider error: " + e.getMessage());
            beneficiary.setVerificationTimestamp(LocalDateTime.now());
            beneficiaryRepository.save(beneficiary);

            return VerificationResult.failure(
                    "Verification service error: " + e.getMessage(),
                    "PROVIDER_ERROR");
        }
    }

    /**
     * Get verification status for a beneficiary.
     */
    @Transactional(readOnly = true)
    public Beneficiary.VerificationStatus getVerificationStatus(Long beneficiaryId, Long authUserId) {
        Beneficiary beneficiary = beneficiaryRepository.findByIdAndAuthUserId(beneficiaryId, authUserId)
                .orElseThrow(() -> new BeneficiaryNotFoundException(
                        "Beneficiary not found: " + beneficiaryId));
        return beneficiary.getVerificationStatus();
    }
}