package com.citicore.gateway.service;

import com.citicore.gateway.dto.BeneficiaryRequest;
import com.citicore.gateway.dto.BeneficiaryResponse;
import com.citicore.gateway.entity.Beneficiary;
import com.citicore.gateway.exception.BeneficiaryNotFoundException;
import com.citicore.gateway.exception.DuplicateBeneficiaryException;
import com.citicore.gateway.exception.BeneficiaryLimitExceededException;
import com.citicore.gateway.repository.BeneficiaryRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class BeneficiaryService {

    private final BeneficiaryRepository beneficiaryRepository;
    private final BeneficiaryLimitService limitService;

    /**
     * Create a new beneficiary for the authenticated user.
     */
    @Transactional
    public BeneficiaryResponse createBeneficiary(BeneficiaryRequest request, Long authUserId) {
        log.info("Creating beneficiary for userId={}", authUserId);

        // Check all applicable limits
        limitService.checkAllAdditionLimits(authUserId);

        // Check for duplicate
        if (beneficiaryRepository.existsByAuthUserIdAndAccountNumberAndIfscCode(
                authUserId, request.getAccountNumber(), request.getIfscCode())) {
            throw new DuplicateBeneficiaryException(
                    "Beneficiary with this account number and IFSC already exists");
        }

        Beneficiary beneficiary = Beneficiary.builder()
                .authUserId(authUserId)
                .nickname(request.getNickname())
                .accountNumber(request.getAccountNumber())
                .ifscCode(request.getIfscCode().toUpperCase())
                .beneficiaryName(request.getBeneficiaryName())
                .verificationStatus(Beneficiary.VerificationStatus.PENDING_VERIFICATION)
                .active(true)
                .build();

        beneficiary = beneficiaryRepository.save(beneficiary);
        log.info("Beneficiary created: id={}, userId={}", beneficiary.getId(), authUserId);

        return BeneficiaryResponse.from(beneficiary);
    }

    /**
     * Get all active beneficiaries for the authenticated user.
     */
    @Transactional(readOnly = true)
    public List<BeneficiaryResponse> getAllBeneficiaries(Long authUserId) {
        return beneficiaryRepository.findByAuthUserIdAndActiveTrue(authUserId)
                .stream()
                .map(BeneficiaryResponse::from)
                .toList();
    }

    /**
     * Get paginated beneficiaries for the authenticated user.
     */
    @Transactional(readOnly = true)
    public Page<BeneficiaryResponse> getBeneficiariesPaged(Long authUserId, Pageable pageable) {
        return beneficiaryRepository.findByAuthUserIdAndActiveTrue(authUserId, pageable)
                .map(BeneficiaryResponse::from);
    }

    /**
     * Get a specific beneficiary by ID (ownership enforced).
     */
    @Transactional(readOnly = true)
    public BeneficiaryResponse getBeneficiaryById(Long beneficiaryId, Long authUserId) {
        Beneficiary beneficiary = beneficiaryRepository.findByIdAndAuthUserId(beneficiaryId, authUserId)
                .orElseThrow(() -> new BeneficiaryNotFoundException(
                        "Beneficiary not found: " + beneficiaryId));
        return BeneficiaryResponse.from(beneficiary);
    }

    /**
     * Update beneficiary (nickname and beneficiaryName only).
     * Account number and IFSC changes require re-verification.
     */
    @Transactional
    public BeneficiaryResponse updateBeneficiary(Long beneficiaryId, BeneficiaryRequest request, Long authUserId) {
        Beneficiary beneficiary = beneficiaryRepository.findByIdAndAuthUserId(beneficiaryId, authUserId)
                .orElseThrow(() -> new BeneficiaryNotFoundException(
                        "Beneficiary not found: " + beneficiaryId));

        // Update allowed fields
        beneficiary.setNickname(request.getNickname());
        beneficiary.setBeneficiaryName(request.getBeneficiaryName());

        // If account number or IFSC changed, reset verification
        if (!beneficiary.getAccountNumber().equals(request.getAccountNumber())
                || !beneficiary.getIfscCode().equalsIgnoreCase(request.getIfscCode())) {

            // Check for duplicate with new details
            if (beneficiaryRepository.existsByAuthUserIdAndAccountNumberAndIfscCode(
                    authUserId, request.getAccountNumber(), request.getIfscCode())) {
                throw new DuplicateBeneficiaryException(
                        "Beneficiary with this account number and IFSC already exists");
            }

            beneficiary.setAccountNumber(request.getAccountNumber());
            beneficiary.setIfscCode(request.getIfscCode().toUpperCase());
            beneficiary.setVerificationStatus(Beneficiary.VerificationStatus.PENDING_VERIFICATION);
            beneficiary.setVerificationProviderRef(null);
            beneficiary.setVerificationTimestamp(null);
            beneficiary.setVerificationFailureReason(null);
        }

        beneficiary = beneficiaryRepository.save(beneficiary);
        log.info("Beneficiary updated: id={}, userId={}", beneficiaryId, authUserId);

        return BeneficiaryResponse.from(beneficiary);
    }

    /**
     * Deactivate (soft delete) a beneficiary.
     */
    @Transactional
    public void deactivateBeneficiary(Long beneficiaryId, Long authUserId) {
        Beneficiary beneficiary = beneficiaryRepository.findByIdAndAuthUserId(beneficiaryId, authUserId)
                .orElseThrow(() -> new BeneficiaryNotFoundException(
                        "Beneficiary not found: " + beneficiaryId));

        beneficiary.setActive(false);
        beneficiaryRepository.save(beneficiary);
        log.info("Beneficiary deactivated: id={}, userId={}", beneficiaryId, authUserId);
    }

    /**
     * Get verified beneficiaries for transfer dropdown.
     */
    @Transactional(readOnly = true)
    public List<BeneficiaryResponse> getVerifiedBeneficiaries(Long authUserId) {
        return beneficiaryRepository.findVerifiedBeneficiariesByAuthUserId(authUserId)
                .stream()
                .map(BeneficiaryResponse::from)
                .toList();
    }
}