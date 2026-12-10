package com.citicore.account.service;

import com.citicore.account.dto.HoldRequest;
import com.citicore.account.dto.HoldResponse;
import com.citicore.account.entity.Account;
import com.citicore.account.entity.AccountHold;
import com.citicore.account.exception.AccountHoldException;
import com.citicore.account.exception.AccountNotFoundException;
import com.citicore.account.repository.AccountHoldRepository;
import com.citicore.account.repository.AccountRepository;
import com.citicore.ledger.dto.JournalEntryRequest;
import com.citicore.ledger.dto.JournalLineRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class AccountHoldService {

    private final AccountHoldRepository holdRepository;
    private final AccountRepository accountRepository;
    private final AccountService accountService;

    /**
     * Create an authorization hold on an account.
     * Reserves funds without changing the ledger balance.
     */
    @Transactional
    public HoldResponse createHold(HoldRequest request, Long authUserId) {
        log.info("Creating hold: account={}, amount={}, ref={}",
                request.getAccountNumber(), request.getAmount(), request.getIdempotencyRef());

        // Check for duplicate idempotency
        if (holdRepository.existsByIdempotencyRef(request.getIdempotencyRef())) {
            log.warn("Duplicate hold idempotency ref: {}", request.getIdempotencyRef());
            return getHoldByIdempotencyRef(request.getIdempotencyRef());
        }

        Account account = accountRepository.findByAccountNumberWithLock(request.getAccountNumber())
                .orElseThrow(() -> new AccountNotFoundException("Account not found: " + request.getAccountNumber()));

        // Validate account status
        if (account.getStatus() != com.citicore.account.entity.AccountStatus.ACTIVE) {
            throw new AccountHoldException("Account is not active: " + account.getStatus());
        }

        // Validate amount
        if (request.getAmount() == null || request.getAmount().compareTo(BigDecimal.ZERO) <= 0) {
            throw new AccountHoldException("Hold amount must be positive");
        }

        // Check available balance
        BigDecimal availableBalance = account.getAvailableBalance();
        if (availableBalance.compareTo(request.getAmount()) < 0) {
            throw new com.citicore.account.exception.InsufficientBalanceException(
                    "Insufficient available balance. Available: " + availableBalance);
        }

        // Create hold
        AccountHold hold = AccountHold.builder()
                .accountNumber(request.getAccountNumber())
                .businessTransactionRef(request.getBusinessTransactionRef())
                .idempotencyRef(request.getIdempotencyRef())
                .amount(request.getAmount())
                .remainingAmount(request.getAmount())
                .currency(request.getCurrency() != null ? request.getCurrency() : "INR")
                .purpose(request.getPurpose())
                .status(com.citicore.account.entity.AccountHold.HoldStatus.ACTIVE)
                .expiryTimestamp(request.getExpiryTimestamp())
                .build();

        holdRepository.save(hold);

        // Update available balance (reserve funds)
        BigDecimal newAvailableBalance = account.getAvailableBalance().subtract(request.getAmount());
        account.setAvailableBalance(newAvailableBalance);
        accountRepository.save(account);

        log.info("Hold created: id={}, account={}, amount={}, available={}",
                hold.getId(), request.getAccountNumber(), request.getAmount(), newAvailableBalance);

        return HoldResponse.from(hold);
    }

    /**
     * Capture a hold - converts the hold to an actual debit.
     * Reduces ledger balance and clears the hold.
     */
    @Transactional
        public HoldResponse captureHold(
        String idempotencyRef,
        String businessTransactionRef,
        BigDecimal captureAmount,
        Long authUserId) {

    log.info("Capturing hold: ref={}, amount={}",
            idempotencyRef, captureAmount);

    // 1. Fetch and lock hold
    AccountHold hold = holdRepository
            .findByIdempotencyRefWithLock(idempotencyRef)
            .orElseThrow(() ->
                    new AccountHoldException("Hold not found"));

    // 2. Validate hold status
    if (!hold.canBeCaptured()) {
        throw new AccountHoldException(
                "Hold cannot be captured: " + hold.getStatus());
    }

    // 3. Validate business transaction reference
    if (!hold.getBusinessTransactionRef()
            .equals(businessTransactionRef)) {
        throw new AccountHoldException(
                "Business transaction reference mismatch");
    }

    // 4. Determine capture amount
    BigDecimal amount = captureAmount != null
            ? captureAmount
            : hold.getRemainingAmount();

    if (amount.compareTo(BigDecimal.ZERO) <= 0) {
        throw new AccountHoldException(
                "Capture amount must be positive");
    }

    if (amount.compareTo(hold.getRemainingAmount()) > 0) {
        throw new AccountHoldException(
                "Capture amount exceeds remaining hold");
    }

    // 5. Lock account
    Account account = accountRepository
            .findByAccountNumberWithLock(hold.getAccountNumber())
            .orElseThrow(() ->
                    new AccountNotFoundException("Account not found"));

    // 6. Verify account ownership
    // Implement this using your actual Account.userId field.
    if (!account.getAuthUserId().equals(authUserId)) {
        throw new AccountHoldException("Unauthorized account access");
    }

    // 7. Debit ledger/account balance ONCE
    account.setBalance(
            account.getBalance().subtract(amount));

    // 8. Update remaining hold
    BigDecimal remaining = hold.getRemainingAmount()
            .subtract(amount);

    hold.setRemainingAmount(remaining);

    if (remaining.compareTo(BigDecimal.ZERO) == 0) {
        hold.setStatus(AccountHold.HoldStatus.CAPTURED);
    } else {
        hold.setStatus(AccountHold.HoldStatus.PARTIALLY_CAPTURED);
    }

    hold.setCapturedAt(LocalDateTime.now());

    holdRepository.save(hold);

    // 9. Recalculate available balance
    BigDecimal activeHolds =
            getActiveHoldsSum(hold.getAccountNumber());

    account.setAvailableBalance(
            account.getBalance().subtract(activeHolds));

    accountRepository.save(account);

    log.info("Hold captured successfully: id={}, amount={}, remaining={}",
            hold.getId(), amount, remaining);

    return HoldResponse.from(hold);
}
    /**
     * Release a hold - returns reserved funds to available balance.
     */
    @Transactional
    public HoldResponse releaseHold(String idempotencyRef, String releaseReason, Long authUserId) {
        log.info("Releasing hold: idempotencyRef={}", idempotencyRef);

        AccountHold hold = holdRepository.findByIdempotencyRef(idempotencyRef)
                .orElseThrow(() -> new AccountHoldException("Hold not found: " + idempotencyRef));

        if (!hold.canBeReleased()) {
            throw new AccountHoldException("Hold cannot be released: status=" + hold.getStatus());
        }

        // Release the hold
        hold.setStatus(com.citicore.account.entity.AccountHold.HoldStatus.RELEASED);
        hold.setReleasedAt(java.time.LocalDateTime.now());
        hold.setRemainingAmount(BigDecimal.ZERO);
        holdRepository.save(hold);

        // Update available balance (release the reserved amount)
        Account account = accountRepository.findByAccountNumberWithLock(hold.getAccountNumber())
                .orElseThrow(() -> new AccountNotFoundException("Account not found: " + hold.getAccountNumber()));

        // Recalculate available balance from ledger balance minus active holds
        java.math.BigDecimal activeHoldsSum = getActiveHoldsSum(hold.getAccountNumber());
        Account accountEntity = accountRepository.findByAccountNumberWithLock(hold.getAccountNumber())
                .orElseThrow(() -> new AccountNotFoundException("Account not found: " + hold.getAccountNumber()));

        accountEntity.setAvailableBalance(accountEntity.getBalance().subtract(
                getActiveHoldsSum(hold.getAccountNumber())));
        accountRepository.save(accountEntity);

        log.info("Hold released: id={}, account={}, reason={}", hold.getId(), hold.getAccountNumber(), releaseReason);

        return HoldResponse.from(hold);
    }

    /**
     * Get active holds sum for an account.
     */
    @Transactional(readOnly = true)
    public java.math.BigDecimal getActiveHoldsSum(String accountNumber) {
        List<com.citicore.account.entity.AccountHold.HoldStatus> activeStatuses = List.of(
                com.citicore.account.entity.AccountHold.HoldStatus.ACTIVE,
                com.citicore.account.entity.AccountHold.HoldStatus.PARTIALLY_CAPTURED
        );
        return holdRepository.getTotalActiveHolds(accountNumber, activeStatuses);
    }

    /**
     * Get hold by idempotency reference.
     */
    @Transactional(readOnly = true)
    public HoldResponse getHoldByIdempotencyRef(String idempotencyRef) {
        AccountHold hold = holdRepository.findByIdempotencyRef(idempotencyRef)
                .orElseThrow(() -> new AccountHoldException("Hold not found: " + idempotencyRef));
        return HoldResponse.from(hold);
    }

    /**
     * Expire old holds (scheduled job).
     */
    @Transactional
    public void expireOldHolds() {
        java.time.LocalDateTime now = java.time.LocalDateTime.now();
        List<com.citicore.account.entity.AccountHold> expiredHolds = holdRepository.findExpiredHolds(now);

        for (com.citicore.account.entity.AccountHold hold : expiredHolds) {
            if (hold.canBeReleased()) {
                hold.setStatus(com.citicore.account.entity.AccountHold.HoldStatus.EXPIRED);
                hold.setReleasedAt(java.time.LocalDateTime.now());
                hold.setRemainingAmount(java.math.BigDecimal.ZERO);
                holdRepository.save(hold);

                // Update available balance
                java.math.BigDecimal activeHoldsSum = getActiveHoldsSum(hold.getAccountNumber());
                Account account = accountRepository.findByAccountNumberWithLock(hold.getAccountNumber())
                        .orElseThrow(() -> new AccountNotFoundException("Account not found: " + hold.getAccountNumber()));
                account.setAvailableBalance(account.getBalance().subtract(getActiveHoldsSum(hold.getAccountNumber())));
                accountRepository.save(account);

                log.info("Hold expired: id={}, account={}", hold.getId(), hold.getAccountNumber());
            }
        }
    }

    /**
     * Get all holds for an account.
     */
    @Transactional(readOnly = true)
    public List<HoldResponse> getAccountHolds(String accountNumber) {
        List<com.citicore.account.entity.AccountHold> holds = holdRepository.findByAccountNumberAndStatusIn(
                accountNumber,
                List.of(
                        com.citicore.account.entity.AccountHold.HoldStatus.ACTIVE,
                        com.citicore.account.entity.AccountHold.HoldStatus.PARTIALLY_CAPTURED,
                        com.citicore.account.entity.AccountHold.HoldStatus.CAPTURED,
                        com.citicore.account.entity.AccountHold.HoldStatus.RELEASED,
                        com.citicore.account.entity.AccountHold.HoldStatus.EXPIRED
                ));
        return holds.stream().map(HoldResponse::from).toList();
    }
}