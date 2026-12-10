package com.citicore.account.controller;

import com.citicore.account.dto.AccountTierRequest;
import com.citicore.account.dto.AccountTierResponse;
import com.citicore.account.dto.FeeScheduleRequest;
import com.citicore.account.dto.FeeScheduleResponse;
import com.citicore.account.entity.FeeSchedule;
import com.citicore.account.service.AccountTierService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1/tiers")
@RequiredArgsConstructor
@Slf4j
public class AccountTierController {

    private final AccountTierService tierService;

    // ─── Account Tier Endpoints ───

    /**
     * POST /api/v1/tiers
     * Create a new account tier.
     * Requires ADMIN permission.
     */
    @PostMapping
    @PreAuthorize("hasPermission('ACCOUNT_TIER', 'CREATE')")
    public ResponseEntity<AccountTierResponse> createTier(@Valid @RequestBody AccountTierRequest request) {
        log.info("POST /tiers: creating tier with code={}", request.getCode());
        AccountTierResponse response = tierService.createTier(request);
        return ResponseEntity.ok(response);
    }

    /**
     * GET /api/v1/tiers
     * Get all account tiers.
     */
    @GetMapping
    @PreAuthorize("hasPermission('ACCOUNT_TIER', 'READ')")
    public ResponseEntity<AccountTierResponse.PageResponse> getAllTiers(
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        Pageable pageable = PageRequest.of(page, size, Sort.by("code").ascending());
        Page<AccountTierResponse> response = tierService.getAllTiersPaged(pageable);
        return ResponseEntity.ok(AccountTierResponse.PageResponse.from(response));
    }

    /**
     * GET /api/v1/tiers/{tierId}
     * Get a specific account tier by ID.
     */
    @GetMapping("/{tierId}")
    @PreAuthorize("hasPermission('ACCOUNT_TIER', 'READ')")
    public ResponseEntity<AccountTierResponse> getTierById(@PathVariable Long tierId) {
        AccountTierResponse response = tierService.getTierById(tierId);
        return ResponseEntity.ok(response);
    }

    /**
     * GET /api/v1/tiers/code/{code}
     * Get a specific account tier by code.
     */
    @GetMapping("/code/{code}")
    @PreAuthorize("hasPermission('ACCOUNT_TIER', 'READ')")
    public ResponseEntity<AccountTierResponse> getTierByCode(@PathVariable String code) {
        AccountTierResponse response = tierService.getTierByCode(code);
        return ResponseEntity.ok(response);
    }

    /**
     * PUT /api/v1/tiers/{tierId}
     * Update an account tier.
     */
    @PutMapping("/{tierId}")
    @PreAuthorize("hasPermission('ACCOUNT_TIER', 'UPDATE')")
    public ResponseEntity<AccountTierResponse> updateTier(
            @PathVariable Long tierId,
            @Valid @RequestBody AccountTierRequest request) {
        log.info("PUT /tiers/{}: updating tier", tierId);
        AccountTierResponse response = tierService.updateTier(tierId, request);
        return ResponseEntity.ok(response);
    }

    /**
     * GET /api/v1/tiers/type/{accountType}
     * Get all active tiers for a specific account type.
     */
    @GetMapping("/type/{accountType}")
    @PreAuthorize("hasPermission('ACCOUNT_TIER', 'READ')")
    public ResponseEntity<List<AccountTierResponse>> getTiersByType(@PathVariable String accountType) {
        List<AccountTierResponse> response = tierService.getActiveTiersByType(
                com.citicore.account.entity.AccountType.valueOf(accountType.toUpperCase()));
        return ResponseEntity.ok(response);
    }

    /**
     * GET /api/v1/tiers/effective
     * Get effective tier for a specific account type and date.
     */
    @GetMapping("/effective")
    @PreAuthorize("hasPermission('ACCOUNT_TIER', 'READ')")
    public ResponseEntity<AccountTierResponse> getEffectiveTier(
            @RequestParam String accountType,
            @RequestParam(required = false) String tierCode,
            @RequestParam(required = false) String date) {

        LocalDate effectiveDate = date != null ? LocalDate.parse(date) : LocalDate.now();
        AccountTierResponse response = tierService.getEffectiveTier(
                com.citicore.account.entity.AccountType.valueOf(accountType.toUpperCase()),
                tierCode,
                effectiveDate);
        return ResponseEntity.ok(response);
    }

    // ─── Fee Schedule Endpoints ───

    /**
     * POST /api/v1/tiers/{tierId}/fees
     * Create a fee schedule for a tier.
     */
    @PostMapping("/{tierId}/fees")
    @PreAuthorize("hasPermission('ACCOUNT_TIER', 'CREATE')")
    public ResponseEntity<FeeScheduleResponse> createFeeSchedule(
            @PathVariable Long tierId,
            @Valid @RequestBody FeeScheduleRequest request) {
        log.info("POST /tiers/{}/fees: creating fee schedule", tierId);
        FeeScheduleResponse response = tierService.createFeeSchedule(request);
        return ResponseEntity.ok(response);
    }

    /**
     * GET /api/v1/tiers/{tierId}/fees
     * Get all fee schedules for a tier.
     */
    @GetMapping("/{tierId}/fees")
    @PreAuthorize("hasPermission('ACCOUNT_TIER', 'READ')")
    public ResponseEntity<List<FeeScheduleResponse>> getFeeSchedules(@PathVariable Long tierId) {
        List<FeeScheduleResponse> response = tierService.getFeeSchedulesByTier(tierId);
        return ResponseEntity.ok(response);
    }

    /**
     * GET /api/v1/tiers/{tierId}/fees/effective
     * Get effective fee schedules for a tier on a specific date.
     */
    @GetMapping("/{tierId}/fees/effective")
    @PreAuthorize("hasPermission('ACCOUNT_TIER', 'READ')")
    public ResponseEntity<List<FeeScheduleResponse>> getEffectiveFees(
            @PathVariable Long tierId,
            @RequestParam(required = false) String date) {
        LocalDate effectiveDate = date != null ? LocalDate.parse(date) : LocalDate.now();
        List<FeeScheduleResponse> response = tierService.getEffectiveFeesByTier(tierId, effectiveDate);
        return ResponseEntity.ok(response);
    }

    /**
     * POST /api/v1/tiers/{tierId}/fees/calculate
     * Calculate a specific fee for a transaction amount.
     */
    @PostMapping("/{tierId}/fees/calculate")
    @PreAuthorize("hasPermission('ACCOUNT_TIER', 'READ')")
    public ResponseEntity<BigDecimal> calculateFee(
            @PathVariable Long tierId,
            @RequestParam FeeSchedule.FeeType feeType,
            @RequestParam BigDecimal transactionAmount,
            @RequestParam(required = false) String date) {
        LocalDate effectiveDate = date != null ? LocalDate.parse(date) : LocalDate.now();
        BigDecimal fee = tierService.calculateFee(tierId, feeType, transactionAmount, date != null ? LocalDate.parse(date) : null);
        return ResponseEntity.ok(fee);
    }

    /**
     * PUT /api/v1/fees/{feeId}
     * Update a fee schedule.
     */
    @PutMapping("/fees/{feeId}")
    @PreAuthorize("hasPermission('ACCOUNT_TIER', 'UPDATE')")
    public ResponseEntity<FeeScheduleResponse> updateFeeSchedule(
            @PathVariable Long feeId,
            @Valid @RequestBody FeeScheduleRequest request) {
        log.info("PUT /fees/{}: updating fee schedule", feeId);
        FeeScheduleResponse response = tierService.updateFeeSchedule(feeId, request);
        return ResponseEntity.ok(response);
    }
}