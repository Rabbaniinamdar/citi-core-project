package com.citicore.gateway.controller;

import com.citicore.gateway.dto.ApiResponse;
import com.citicore.gateway.dto.BeneficiaryRequest;
import com.citicore.gateway.dto.BeneficiaryResponse;
import com.citicore.gateway.service.BeneficiaryService;
import com.citicore.gateway.service.BeneficiaryVerificationService;
import com.citicore.gateway.verification.VerificationResult;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/beneficiaries")
@RequiredArgsConstructor
public class BeneficiaryController {

    private final BeneficiaryService beneficiaryService;
    private final BeneficiaryVerificationService verificationService;

    /**
     * POST /api/v1/beneficiaries
     * Create a new beneficiary for the authenticated user.
     */
    @PostMapping
    public ResponseEntity<ApiResponse<BeneficiaryResponse>> createBeneficiary(
            @Valid @RequestBody BeneficiaryRequest request) {
        Long authUserId = getAuthUserId();
        BeneficiaryResponse response = beneficiaryService.createBeneficiary(request, authUserId);
        return ResponseEntity.ok(ApiResponse.success("Beneficiary created successfully", response));
    }

    /**
     * GET /api/v1/beneficiaries
     * Get all active beneficiaries for the authenticated user.
     */
    @GetMapping
    public ResponseEntity<ApiResponse<List<BeneficiaryResponse>>> getAllBeneficiaries() {
        Long authUserId = getAuthUserId();
        List<BeneficiaryResponse> response = beneficiaryService.getAllBeneficiaries(authUserId);
        return ResponseEntity.ok(ApiResponse.success("Beneficiaries fetched successfully", response));
    }

    /**
     * GET /api/v1/beneficiaries/paged
     * Get paginated beneficiaries for the authenticated user.
     */
    @GetMapping("/paged")
    public ResponseEntity<ApiResponse<Page<BeneficiaryResponse>>> getBeneficiariesPaged(
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        Long authUserId = getAuthUserId();
        Pageable pageable = PageRequest.of(page, size, Sort.by("createdAt").descending());
        Page<BeneficiaryResponse> response = beneficiaryService.getBeneficiariesPaged(authUserId, pageable);
        return ResponseEntity.ok(ApiResponse.success("Beneficiaries fetched successfully", response));
    }

    /**
     * GET /api/v1/beneficiaries/{beneficiaryId}
     * Get a specific beneficiary by ID (ownership enforced).
     */
    @GetMapping("/{beneficiaryId}")
    public ResponseEntity<ApiResponse<BeneficiaryResponse>> getBeneficiaryById(
            @PathVariable Long beneficiaryId) {
        Long authUserId = getAuthUserId();
        BeneficiaryResponse response = beneficiaryService.getBeneficiaryById(beneficiaryId, authUserId);
        return ResponseEntity.ok(ApiResponse.success("Beneficiary fetched successfully", response));
    }

    /**
     * PUT /api/v1/beneficiaries/{beneficiaryId}
     * Update beneficiary (nickname and beneficiaryName only).
     * Account number and IFSC changes reset verification status.
     */
    @PutMapping("/{beneficiaryId}")
    public ResponseEntity<ApiResponse<BeneficiaryResponse>> updateBeneficiary(
            @PathVariable Long beneficiaryId,
            @Valid @RequestBody BeneficiaryRequest request) {
        Long authUserId = getAuthUserId();
        BeneficiaryResponse response = beneficiaryService.updateBeneficiary(beneficiaryId, request, authUserId);
        return ResponseEntity.ok(ApiResponse.success("Beneficiary updated successfully", response));
    }

    /**
     * DELETE /api/v1/beneficiaries/{beneficiaryId}
     * Deactivate (soft delete) a beneficiary.
     */
    @DeleteMapping("/{beneficiaryId}")
    public ResponseEntity<ApiResponse<Void>> deactivateBeneficiary(
            @PathVariable Long beneficiaryId) {
        Long authUserId = getAuthUserId();
        beneficiaryService.deactivateBeneficiary(beneficiaryId, authUserId);
        return ResponseEntity.ok(ApiResponse.success("Beneficiary deactivated successfully", null));
    }

    /**
     * GET /api/v1/beneficiaries/verified
     * Get verified beneficiaries for transfer dropdown.
     */
    @GetMapping("/verified")
    public ResponseEntity<ApiResponse<List<BeneficiaryResponse>>> getVerifiedBeneficiaries() {
        Long authUserId = getAuthUserId();
        List<BeneficiaryResponse> response = beneficiaryService.getVerifiedBeneficiaries(authUserId);
        return ResponseEntity.ok(ApiResponse.success("Verified beneficiaries fetched successfully", response));
    }

    /**
     * POST /api/v1/beneficiaries/{beneficiaryId}/verify
     * Initiate penny drop verification for a beneficiary.
     */
    @PostMapping("/{beneficiaryId}/verify")
    public ResponseEntity<ApiResponse<VerificationResult>> verifyBeneficiary(
            @PathVariable Long beneficiaryId) {
        Long authUserId = getAuthUserId();
        VerificationResult result = verificationService.verifyBeneficiary(beneficiaryId, authUserId);

        if (result.isSuccess()) {
            return ResponseEntity.ok(ApiResponse.success("Beneficiary verified successfully", result));
        } else {
            return ResponseEntity.badRequest().body(ApiResponse.failure(
                    "VERIFICATION_FAILED",
                    result.getFailureReason()));
        }
    }

    /**
     * POST /api/v1/beneficiaries/{beneficiaryId}/verify-name
     * Verify beneficiary name match (without monetary transfer).
     */
    @PostMapping("/{beneficiaryId}/verify-name")
    public ResponseEntity<ApiResponse<VerificationResult>> verifyBeneficiaryNameMatch(
            @PathVariable Long beneficiaryId,
            @RequestParam String expectedName) {
        Long authUserId = getAuthUserId();
        VerificationResult result = verificationService.verifyBeneficiaryNameMatch(beneficiaryId, authUserId, expectedName);

        if (result.isSuccess()) {
            return ResponseEntity.ok(ApiResponse.success("Name match verification successful", result));
        } else {
            return ResponseEntity.badRequest().body(ApiResponse.failure(
                    "VERIFICATION_FAILED",
                    result.getFailureReason()));
        }
    }

    /**
     * GET /api/v1/beneficiaries/{beneficiaryId}/verification-status
     * Get current verification status for a beneficiary.
     */
    @GetMapping("/{beneficiaryId}/verification-status")
    public ResponseEntity<ApiResponse<String>> getVerificationStatus(
            @PathVariable Long beneficiaryId) {
        Long authUserId = getAuthUserId();
        String status = verificationService.getVerificationStatus(beneficiaryId, authUserId).name();
        return ResponseEntity.ok(ApiResponse.success("Verification status fetched", status));
    }

    private Long getAuthUserId() {
        return (Long) SecurityContextHolder.getContext().getAuthentication().getPrincipal();
    }
}