package com.citicore.account.controller;

import com.citicore.account.dto.ApiResponse;
import com.citicore.account.dto.NomineeRequest;
import com.citicore.account.dto.NomineeResponse;
import com.citicore.account.service.NomineeService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/nominees")
@RequiredArgsConstructor
@Slf4j
public class NomineeController {

    private final NomineeService nomineeService;

    /**
     * POST /api/v1/nominees
     * Add or update a nominee for an account.
     * Only one active nominee per account is allowed.
     */
    @PreAuthorize("hasRole('CUSTOMER')")
    @PostMapping
    public ResponseEntity<ApiResponse<NomineeResponse>> addOrUpdateNominee(@Valid @RequestBody NomineeRequest request) {
        Long authUserId = getAuthUserId();
        log.info("Adding/updating nominee: account={}, name={}, userId={}",
                request.getAccountNumber(), request.getNomineeName(), authUserId);

        NomineeResponse response = nomineeService.addOrUpdateNominee(request, authUserId);
        return ResponseEntity.ok(ApiResponse.success("Nominee added/updated successfully", response));
    }

    /**
     * GET /api/v1/nominees/{accountNumber}
     * Get active nominee for an account.
     */
    @PreAuthorize("hasRole('CUSTOMER')")
    @GetMapping("/{accountNumber}")
    public ResponseEntity<ApiResponse<NomineeResponse>> getNominee(@PathVariable String accountNumber) {
        Long authUserId = getAuthUserId();
        log.info("Getting nominee for account: {}, userId={}", accountNumber, authUserId);

        NomineeResponse response = nomineeService.getNominee(accountNumber, authUserId);
        return ResponseEntity.ok(ApiResponse.success("Nominee fetched", response));
    }

    /**
     * GET /api/v1/nominees/{accountNumber}/all
     * Get all nominees for an account (including inactive).
     */
    @PreAuthorize("hasRole('CUSTOMER')")
    @GetMapping("/{accountNumber}/all")
    public ResponseEntity<ApiResponse<List<NomineeResponse>>> getAllNominees(@PathVariable String accountNumber) {
        Long authUserId = getAuthUserId();
        log.info("Getting all nominees for account: {}, userId={}", accountNumber, authUserId);

        List<NomineeResponse> response = nomineeService.getAllNominees(accountNumber, authUserId);
        return ResponseEntity.ok(ApiResponse.success("All nominees fetched", response));
    }

    /**
     * DELETE /api/v1/nominees/{accountNumber}
     * Remove (deactivate) nominee for an account.
     */
    @PreAuthorize("hasRole('CUSTOMER')")
    @DeleteMapping("/{accountNumber}")
    public ResponseEntity<ApiResponse<String>> removeNominee(@PathVariable String accountNumber) {
        Long authUserId = getAuthUserId();
        log.info("Removing nominee for account: {}, userId={}", accountNumber, authUserId);

        nomineeService.removeNominee(accountNumber, authUserId);
        return ResponseEntity.ok(ApiResponse.success("Nominee removed successfully", accountNumber));
    }

    private Long getAuthUserId() {
        return (Long) SecurityContextHolder.getContext().getAuthentication().getPrincipal();
    }
}