    package com.citicore.account.controller;

    import com.citicore.account.dto.ApiResponse;
    import com.citicore.account.dto.HoldRequest;
    import com.citicore.account.dto.HoldResponse;
    import com.citicore.account.service.AccountHoldService;
    import jakarta.validation.Valid;
    import lombok.RequiredArgsConstructor;
    import lombok.extern.slf4j.Slf4j;
    import org.springframework.http.ResponseEntity;
    import org.springframework.security.access.prepost.PreAuthorize;
    import org.springframework.security.core.context.SecurityContextHolder;
    import org.springframework.web.bind.annotation.*;

    import java.math.BigDecimal;
    import java.util.List;

    @RestController
    @RequestMapping("/api/v1/holds")
    @RequiredArgsConstructor
    @Slf4j
    public class HoldController {

        private final AccountHoldService holdService;

        /**
         * POST /api/v1/holds
         * Create an authorization hold on an account.
         * Reserves funds without changing the ledger balance.
         */
        @PreAuthorize("hasRole('CUSTOMER')")
        @PostMapping
        public ResponseEntity<ApiResponse<HoldResponse>> createHold(@Valid @RequestBody HoldRequest request) {
            Long authUserId = getAuthUserId();
            log.info("Creating hold: account={}, amount={}, ref={}, userId={}",
                    request.getAccountNumber(), request.getAmount(), request.getIdempotencyRef(), authUserId);

            HoldResponse response = holdService.createHold(request, authUserId);
            return ResponseEntity.ok(ApiResponse.success("Hold created successfully", response));
        }

        /**
         * POST /api/v1/holds/capture
         * Capture a hold - converts the hold to an actual debit.
         * Reduces ledger balance and clears the hold.
         */
        @PreAuthorize("hasRole('CUSTOMER')")
        @PostMapping("/capture")
        public ResponseEntity<ApiResponse<HoldResponse>> captureHold(
                @RequestParam String idempotencyRef,
                @RequestParam String businessTransactionRef,
                @RequestParam(required = false) BigDecimal captureAmount) {
            Long authUserId = getAuthUserId();
            log.info("Capturing hold: idempotencyRef={}, amount={}, userId={}",
                    idempotencyRef, captureAmount, authUserId);

            HoldResponse response = holdService.captureHold(idempotencyRef, businessTransactionRef, captureAmount, authUserId);
            return ResponseEntity.ok(ApiResponse.success("Hold captured successfully", response));
        }

        /**
         * POST /api/v1/holds/release
         * Release a hold - returns reserved funds to available balance.
         */
        @PreAuthorize("hasRole('CUSTOMER')")
        @PostMapping("/release")
        public ResponseEntity<ApiResponse<HoldResponse>> releaseHold(
                @RequestParam String idempotencyRef,
                @RequestParam String releaseReason) {
            Long authUserId = getAuthUserId();
            log.info("Releasing hold: idempotencyRef={}, reason={}, userId={}",
                    idempotencyRef, releaseReason, authUserId);

            HoldResponse response = holdService.releaseHold(idempotencyRef, releaseReason, authUserId);
            return ResponseEntity.ok(ApiResponse.success("Hold released successfully", response));
        }

        /**
         * GET /api/v1/holds/{idempotencyRef}
         * Get hold details by idempotency reference.
         */
        @PreAuthorize("hasRole('CUSTOMER')")
        @GetMapping("/{idempotencyRef}")
        public ResponseEntity<ApiResponse<HoldResponse>> getHold(@PathVariable String idempotencyRef) {
            Long authUserId = getAuthUserId();
            log.info("Getting hold: idempotencyRef={}, userId={}", idempotencyRef, authUserId);

            HoldResponse response = holdService.getHoldByIdempotencyRef(idempotencyRef);
            return ResponseEntity.ok(ApiResponse.success("Hold fetched", response));
        }

        /**
         * GET /api/v1/holds/account/{accountNumber}
         * Get all active holds for an account.
         */
        @PreAuthorize("hasRole('CUSTOMER')")
        @GetMapping("/account/{accountNumber}")
        public ResponseEntity<ApiResponse<List<HoldResponse>>> getAccountHolds(@PathVariable String accountNumber) {
            Long authUserId = getAuthUserId();
            log.info("Getting holds for account: accountNumber={}, userId={}", accountNumber, authUserId);

            // Verify ownership would be done in service layer
            // For now, we'll use the repository directly
            List<HoldResponse> holds = holdService.getAccountHolds(accountNumber);
            return ResponseEntity.ok(ApiResponse.success("Holds fetched", holds));
        }

        /**
         * GET /api/v1/holds/account/{accountNumber}/sum
         * Get total active holds sum for an account.
         */
        @PreAuthorize("hasRole('CUSTOMER')")
        @GetMapping("/account/{accountNumber}/sum")
        public ResponseEntity<ApiResponse<BigDecimal>> getActiveHoldsSum(@PathVariable String accountNumber) {
            Long authUserId = getAuthUserId();
            log.info("Getting active holds sum for account: accountNumber={}, userId={}", accountNumber, authUserId);

            BigDecimal sum = holdService.getActiveHoldsSum(accountNumber);
            return ResponseEntity.ok(ApiResponse.success("Active holds sum fetched", sum));
        }

        private Long getAuthUserId() {
            return (Long) SecurityContextHolder.getContext().getAuthentication().getPrincipal();
        }
    }