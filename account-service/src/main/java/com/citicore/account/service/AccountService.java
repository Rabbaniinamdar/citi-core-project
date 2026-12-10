package com.citicore.account.service;

import com.citicore.account.client.LedgerClient;
import com.citicore.account.config.PrimaryRead;
import com.citicore.account.config.ReadOnly;
import com.citicore.account.dto.CloseAccountRequest;
import com.citicore.account.entity.*;
import com.citicore.account.exception.*;
import com.citicore.account.repository.*;
import com.citicore.events.account.AccountEvent;
import com.citicore.events.account.AccountEventType;
import com.citicore.ledger.dto.JournalEntryRequest;
import com.citicore.ledger.dto.JournalLineRequest;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Service
public class AccountService {

    private static final Logger log =
            LoggerFactory.getLogger(AccountService.class);

    private static final String ACCOUNT_EVENTS_TOPIC =
            "account-events-topic";

    private static final long CACHE_TTL_MINUTES = 5L;

    private final AccountRepository accountRepository;
    private final AccountStatementRepository statementRepository;
    private final AccountNumberGenerator numberGenerator;
    private final RedisTemplate<String, Object> redisTemplate;
    private final AccountOutboxRepository accountOutboxRepository;
    private final ObjectMapper objectMapper;
    private final LedgerClient ledgerClient;
    private final AccountTierService tierService;
    private final AccountHoldService holdService;
    private final InterestAccrualService interestAccrualService;

    @Value("${citicore.account.min-savings-balance}")
    private BigDecimal minSavings;

    @Value("${citicore.account.min-current-balance}")
    private BigDecimal minCurrent;

    public AccountService(
            AccountRepository accountRepository,
            AccountStatementRepository statementRepository,
            AccountNumberGenerator numberGenerator,
            RedisTemplate<String, Object> redisTemplate,
            AccountOutboxRepository accountOutboxRepository,
            ObjectMapper objectMapper,
            LedgerClient ledgerClient,
            AccountTierService tierService,
            AccountHoldService holdService,
            InterestAccrualService interestAccrualService) {

        this.accountRepository = accountRepository;
        this.statementRepository = statementRepository;
        this.numberGenerator = numberGenerator;
        this.redisTemplate = redisTemplate;
        this.accountOutboxRepository = accountOutboxRepository;
        this.objectMapper = objectMapper;
        this.ledgerClient = ledgerClient;
        this.tierService = tierService;
        this.holdService = holdService;
        this.interestAccrualService = interestAccrualService;
    }

    // ============================================================
    // ACCOUNT CREATION
    // ============================================================

    @PreAuthorize("hasPermission('ACCOUNT', 'CREATE')")
    @Transactional
    public Account createAccount(
            AccountType type,
            BigDecimal initialDeposit,
            Long userId,
            String email) {

        validateRequiredAccountData(type, userId);
        validateNonNegativeAmount(initialDeposit);

        BigDecimal openingAmount =
                initialDeposit == null ? BigDecimal.ZERO : initialDeposit;

        if (accountRepository.existsByAuthUserIdAndAccountType(userId, type)) {
            throw new DuplicateAccountException(
                    "Account already exists for type: " + type);
        }

        checkMinimumBalance(type, openingAmount);

        AccountTier tier = getDefaultTierForType(type, openingAmount);

        boolean firstAccount =
                accountRepository.findByAuthUserId(userId).isEmpty();

        String accountNumber = numberGenerator.generateAccountNumber();

        Account account = new Account.Builder()
                .accountNumber(accountNumber)
                .authUserId(userId)
                .accountType(type)
                .balance(openingAmount)
                .isDefault(firstAccount)
                .build();

        // Keep ledger and available balances consistent at account opening.
        account.setAvailableBalance(openingAmount);

        accountRepository.save(account);

        String txnRef = "ACC_OPEN_" + UUID.randomUUID();

        statementRepository.save(
                new AccountStatement.Builder()
                        .txnRef(txnRef)
                        .accountNumber(accountNumber)
                        .transactionType(TransactionType.CREDIT)
                        .amount(openingAmount)
                        .balanceAfterTxn(openingAmount)
                        .description("Account Opening Deposit")
                        .build()
        );

        if (openingAmount.compareTo(BigDecimal.ZERO) > 0) {
            postInitialFundingJournal(
                    accountNumber,
                    openingAmount,
                    txnRef,
                    userId
            );
        }

        saveToOutbox(
                new AccountEvent(
                        AccountEventType.ACCOUNT_CREATED,
                        accountNumber,
                        email,
                        openingAmount,
                        txnRef
                ),
                accountNumber,
                ACCOUNT_EVENTS_TOPIC
        );

        evictBalanceCacheAfterCommit(accountNumber);

        log.info("Account created successfully: accountNumber={}, userId={}",
                accountNumber, userId);

        return account;
    }

    private AccountTier getDefaultTierForType(
            AccountType type,
            BigDecimal initialDeposit) {

        List<com.citicore.account.dto.AccountTierResponse> tiers =
                tierService.getEffectiveTiersByType(type, LocalDate.now());

        if (tiers == null || tiers.isEmpty()) {
            log.warn("No effective tier found for account type: {}", type);
            return null;
        }

        for (com.citicore.account.dto.AccountTierResponse tier : tiers) {

            BigDecimal minDeposit = tier.getMinOpeningDeposit();
            BigDecimal minBalance = tier.getMinBalance();

            boolean depositEligible =
                    minDeposit == null ||
                    initialDeposit.compareTo(minDeposit) >= 0;

            boolean balanceEligible =
                    minBalance == null ||
                    initialDeposit.compareTo(minBalance) >= 0;

            if (depositEligible && balanceEligible) {
                return convertToEntity(tier);
            }
        }

        throw new IllegalArgumentException(
                "Opening deposit does not satisfy any configured account tier");
    }

    private AccountTier convertToEntity(
            com.citicore.account.dto.AccountTierResponse response) {

        return AccountTier.builder()
                .id(response.getId())
                .code(response.getCode())
                .name(response.getName())
                .description(response.getDescription())
                .accountType(response.getAccountType())
                .minBalance(response.getMinBalance())
                .minOpeningDeposit(response.getMinOpeningDeposit())
                .annualInterestRate(response.getAnnualInterestRate())
                .effectiveFrom(response.getEffectiveFrom())
                .effectiveTo(response.getEffectiveTo())
                .isActive(response.getIsActive())
                .build();
    }

    // ============================================================
    // ACCOUNT READ OPERATIONS
    // ============================================================

    @PreAuthorize("hasPermission('ACCOUNT', 'STATEMENT')")
    @PrimaryRead
    @Transactional(readOnly = true)
    public BigDecimal getBalance(String accNo) {

        validateAccountNumber(accNo);

        String cacheKey = balanceCacheKey(accNo);

        try {
            Object cached = redisTemplate.opsForValue().get(cacheKey);

            if (cached != null) {
                return new BigDecimal(cached.toString());
            }
        } catch (Exception ex) {
            log.warn("Redis read failed for account {}", accNo, ex);
        }

        Account account = accountRepository.findByAccountNumber(accNo)
                .orElseThrow(() ->
                        new AccountNotFoundException(
                                "Account not found: " + accNo));

        cacheBalanceAfterCommit(accNo, account.getBalance());

        return account.getBalance();
    }

    @PrimaryRead
    @Transactional(readOnly = true)
    public BigDecimal getBalance(String accNo, Long authUserId) {

        assertOwnership(accNo, authUserId);

        String cacheKey = balanceCacheKey(accNo);

        try {
            Object cached = redisTemplate.opsForValue().get(cacheKey);

            if (cached != null) {
                return new BigDecimal(cached.toString());
            }
        } catch (Exception ex) {
            log.warn("Redis read failed for account {}", accNo, ex);
        }

        Account account = accountRepository.findByAccountNumber(accNo)
                .orElseThrow(() ->
                        new AccountNotFoundException(
                                "Account not found: " + accNo));

        cacheBalanceAfterCommit(accNo, account.getBalance());

        return account.getBalance();
    }

    @PreAuthorize("hasPermission('ACCOUNT', 'READ')")
    @ReadOnly
    @Transactional(readOnly = true)
    public List<Account> getMyAccounts(Long userId) {

        validateUserId(userId);

        return accountRepository.findByAuthUserId(userId);
    }

    @PreAuthorize("hasPermission('ACCOUNT', 'READ')")
    @ReadOnly
    @Transactional(readOnly = true)
    public Account getDefaultAccount(Long userId) {

        validateUserId(userId);

        return accountRepository
                .findByAuthUserIdAndIsDefaultTrue(userId)
                .orElseThrow(() ->
                        new AccountNotFoundException(
                                "No default account found for user: " + userId));
    }

    @PreAuthorize("hasPermission('ACCOUNT', 'STATEMENT')")
    @ReadOnly
    @Transactional(readOnly = true)
    public List<AccountStatement> getMiniStatement(String accNo) {

        validateAccountNumber(accNo);

        return statementRepository
                .findTop10ByAccountNumberOrderByCreatedAtDesc(accNo);
    }

    @ReadOnly
    @Transactional(readOnly = true)
    public List<AccountStatement> getMiniStatement(
            String accNo,
            Long authUserId) {

        assertOwnership(accNo, authUserId);

        return statementRepository
                .findTop10ByAccountNumberOrderByCreatedAtDesc(accNo);
    }

    @PreAuthorize("hasPermission('ACCOUNT', 'STATEMENT')")
    @ReadOnly
    @Transactional(readOnly = true)
    public Page<AccountStatement> getStatement(
            String accNo,
            @Min(value = 0, message = "Page number must be >= 0") int page,
            @Min(value = 1, message = "Page size must be >= 1")
            @Max(value = 100, message = "Page size must not exceed 100") int size,
            LocalDate startDate,
            LocalDate endDate) {

        validateStatementRequest(accNo, page, size, startDate, endDate);

        if (startDate != null) {
            return statementRepository.findByAccountNumberAndDateRange(
                    accNo,
                    startDate,
                    endDate,
                    PageRequest.of(page, size)
            );
        }

        return statementRepository.findByAccountNumberOrderByCreatedAtDesc(
                accNo,
                PageRequest.of(page, size)
        );
    }

    @ReadOnly
    @Transactional(readOnly = true)
    public Page<AccountStatement> getStatement(
            String accNo,
            int page,
            int size,
            LocalDate startDate,
            LocalDate endDate,
            Long authUserId) {

        assertOwnership(accNo, authUserId);
        validateStatementRequest(accNo, page, size, startDate, endDate);

        if (startDate != null) {
            return statementRepository.findByAccountNumberAndDateRange(
                    accNo,
                    startDate,
                    endDate,
                    PageRequest.of(page, size)
            );
        }

        return statementRepository.findByAccountNumberOrderByCreatedAtDesc(
                accNo,
                PageRequest.of(page, size)
        );
    }

    @ReadOnly
    @Transactional(readOnly = true)
    public BigDecimal getMyBalance(Long userId) {

        validateUserId(userId);

        Account account = getDefaultAccount(userId);

        return getBalance(account.getAccountNumber(), userId);
    }

    @PrimaryRead
    @Transactional(readOnly = true)
    public BigDecimal getAvailableBalance(
            String accNo,
            Long authUserId) {

        assertOwnership(accNo, authUserId);

        String cacheKey = availableBalanceCacheKey(accNo);

        try {
            Object cached = redisTemplate.opsForValue().get(cacheKey);

            if (cached != null) {
                return new BigDecimal(cached.toString());
            }
        } catch (Exception ex) {
            log.warn("Redis available-balance read failed for {}", accNo, ex);
        }

        Account account = accountRepository.findByAccountNumber(accNo)
                .orElseThrow(() ->
                        new AccountNotFoundException(
                                "Account not found: " + accNo));

        cacheAvailableBalanceAfterCommit(
                accNo,
                account.getAvailableBalance()
        );

        return account.getAvailableBalance();
    }

    // ============================================================
    // TRANSFER PRE-VALIDATION
    // ============================================================

    /*
     * This method is only a preliminary validation.
     * It must not be treated as the final debit authorization.
     *
     * debit() performs the final check under a database lock.
     */
    @PrimaryRead
    @Transactional(readOnly = true)
    public void validateTransfer(String accNo, BigDecimal amount) {

        validateAccountNumber(accNo);
        validateAmount(amount);

        Account account = accountRepository.findByAccountNumber(accNo)
                .orElseThrow(() ->
                        new AccountNotFoundException(
                                "Account not found: " + accNo));

        if (account.getAvailableBalance().compareTo(amount) < 0) {
            throw new InsufficientBalanceException(
                    "Insufficient available balance. Available: " +
                            account.getAvailableBalance());
        }

        BigDecimal projectedBalance =
                account.getBalance().subtract(amount);

        checkMinimumBalance(
                account.getAccountType(),
                projectedBalance
        );
    }

    // ============================================================
    // DEBIT
    // ============================================================

    @PreAuthorize("hasPermission('ACCOUNT', 'WITHDRAW')")
    @Transactional
    public void debit(
            String accNo,
            BigDecimal amount,
            String txnRef,
            Long authUserId,
            String email) {

        validateAccountNumber(accNo);
        validateAmount(amount);
        validateTransactionReference(txnRef);
        validateUserId(authUserId);

        /*
         * This is only an early duplicate check.
         * A UNIQUE database constraint on txn_ref is still required
         * to prevent concurrent duplicate transactions.
         */
        if (statementRepository.existsByTxnRef(txnRef)) {
            log.warn("Duplicate debit request ignored: txnRef={}", txnRef);
            return;
        }

        Account account = accountRepository
                .findByAccountNumberWithLock(accNo)
                .orElseThrow(() ->
                        new AccountNotFoundException(
                                "Account not found: " + accNo));

        assertAccountOwner(account, authUserId);

        if (account.getAvailableBalance().compareTo(amount) < 0) {
            throw new InsufficientBalanceException(
                    "Insufficient available balance: " +
                            account.getAvailableBalance());
        }

        BigDecimal newBalance =
                account.getBalance().subtract(amount);

        BigDecimal newAvailableBalance =
                account.getAvailableBalance().subtract(amount);

        checkMinimumBalance(
                account.getAccountType(),
                newBalance
        );

        account.setBalance(newBalance);
        account.setAvailableBalance(newAvailableBalance);

        accountRepository.save(account);

        statementRepository.save(
                new AccountStatement.Builder()
                        .txnRef(txnRef)
                        .accountNumber(accNo)
                        .transactionType(TransactionType.DEBIT)
                        .amount(amount)
                        .balanceAfterTxn(newBalance)
                        .description("Debit Transaction")
                        .build()
        );

        postWithdrawalJournal(
                accNo,
                amount,
                txnRef,
                authUserId
        );

        saveToOutbox(
                new AccountEvent(
                        AccountEventType.ACCOUNT_DEBITED,
                        accNo,
                        email,
                        amount,
                        txnRef
                ),
                accNo,
                ACCOUNT_EVENTS_TOPIC
        );

        evictBalanceCacheAfterCommit(accNo);
    }

    // ============================================================
    // CREDIT
    // ============================================================

    /*
     * Customer deposit entry point.
     * This method always requires the destination account to belong
     * to the authenticated customer.
     */
    @PreAuthorize("hasPermission('ACCOUNT', 'DEPOSIT')")
    @Transactional
    public void credit(
            String accNo,
            BigDecimal amount,
            String txnRef,
            Long authUserId,
            String email) {

        validateUserId(authUserId);

        creditCustomerDeposit(
                accNo,
                amount,
                txnRef,
                authUserId,
                email
        );
    }

    /*
     * Internal transfer credit entry point.
     * The source account must be explicitly provided.
     *
     * Do not infer the source account from email or txnRef.
     */
    @Transactional
    public void credit(
            String accNo,
            BigDecimal amount,
            String txnRef,
            Long authUserId,
            String email,
            String fromAccount) {

        validateAccountNumber(fromAccount);

        validateAccountNumber(accNo);
        validateAmount(amount);
        validateTransactionReference(txnRef);

        if (fromAccount.equals(accNo)) {
            throw new IllegalArgumentException(
                    "Source and destination accounts cannot be the same");
        }

        if (statementRepository.existsByTxnRef(txnRef)) {
            log.warn("Duplicate credit request ignored: txnRef={}", txnRef);
            return;
        }

        Account account = accountRepository
                .findByAccountNumberWithLock(accNo)
                .orElseThrow(() ->
                        new AccountNotFoundException(
                                "Account not found: " + accNo));

        applyCredit(
                account,
                amount,
                txnRef,
                "Transfer Credit"
        );

        postTransferCreditJournal(
                fromAccount,
                accNo,
                amount,
                txnRef,
                authUserId
        );

        saveToOutbox(
                new AccountEvent(
                        AccountEventType.ACCOUNT_CREDITED,
                        accNo,
                        email,
                        amount,
                        txnRef
                ),
                accNo,
                ACCOUNT_EVENTS_TOPIC
        );

        evictBalanceCacheAfterCommit(accNo);
    }

    private void creditCustomerDeposit(
            String accNo,
            BigDecimal amount,
            String txnRef,
            Long authUserId,
            String email) {

        validateAccountNumber(accNo);
        validateAmount(amount);
        validateTransactionReference(txnRef);

        if (statementRepository.existsByTxnRef(txnRef)) {
            log.warn("Duplicate customer deposit ignored: txnRef={}", txnRef);
            return;
        }

        Account account = accountRepository
                .findByAccountNumberWithLock(accNo)
                .orElseThrow(() ->
                        new AccountNotFoundException(
                                "Account not found: " + accNo));

        assertAccountOwner(account, authUserId);

        applyCredit(
                account,
                amount,
                txnRef,
                "Customer Deposit"
        );

        postDepositJournal(
                accNo,
                amount,
                txnRef,
                authUserId
        );

        saveToOutbox(
                new AccountEvent(
                        AccountEventType.ACCOUNT_CREDITED,
                        accNo,
                        email,
                        amount,
                        txnRef
                ),
                accNo,
                ACCOUNT_EVENTS_TOPIC
        );

        evictBalanceCacheAfterCommit(accNo);
    }

    private void applyCredit(
            Account account,
            BigDecimal amount,
            String txnRef,
            String description) {

        BigDecimal newBalance =
                account.getBalance().add(amount);

        BigDecimal newAvailableBalance =
                account.getAvailableBalance().add(amount);

        account.setBalance(newBalance);
        account.setAvailableBalance(newAvailableBalance);

        accountRepository.save(account);

        statementRepository.save(
                new AccountStatement.Builder()
                        .txnRef(txnRef)
                        .accountNumber(account.getAccountNumber())
                        .transactionType(TransactionType.CREDIT)
                        .amount(amount)
                        .balanceAfterTxn(newBalance)
                        .description(description)
                        .build()
        );
    }

    // ============================================================
    // DEPOSIT AND WITHDRAW WRAPPERS
    // ============================================================

    @PreAuthorize("hasPermission('ACCOUNT', 'DEPOSIT')")
    @Transactional
    public void deposit(
            String accNo,
            BigDecimal amount,
            String txnRef,
            Long authUserId,
            String email) {

        creditCustomerDeposit(
                accNo,
                amount,
                txnRef,
                authUserId,
                email
        );
    }

    @PreAuthorize("hasPermission('ACCOUNT', 'WITHDRAW')")
    @Transactional
    public void withdraw(
            String accNo,
            BigDecimal amount,
            String txnRef,
            Long authUserId,
            String email) {

        debit(
                accNo,
                amount,
                txnRef,
                authUserId,
                email
        );
    }

    // ============================================================
    // VALIDATION HELPERS
    // ============================================================

    private void validateAmount(BigDecimal amount) {

        if (amount == null ||
                amount.compareTo(BigDecimal.ZERO) <= 0) {

            throw new IllegalArgumentException(
                    "Amount must be greater than zero");
        }
    }

    private void validateNonNegativeAmount(BigDecimal amount) {

        if (amount != null &&
                amount.compareTo(BigDecimal.ZERO) < 0) {

            throw new IllegalArgumentException(
                    "Amount cannot be negative");
        }
    }

    private void validateAccountNumber(String accNo) {

        if (accNo == null || accNo.isBlank()) {
            throw new IllegalArgumentException(
                    "Account number is required");
        }
    }

    private void validateTransactionReference(String txnRef) {

        if (txnRef == null || txnRef.isBlank()) {
            throw new IllegalArgumentException(
                    "Transaction reference is required");
        }
    }

    private void validateUserId(Long userId) {

        if (userId == null) {
            throw new IllegalArgumentException(
                    "Authenticated user ID is required");
        }
    }

    private void validateRequiredAccountData(
            AccountType type,
            Long userId) {

        if (type == null) {
            throw new IllegalArgumentException(
                    "Account type is required");
        }

        validateUserId(userId);
    }

    private void validateStatementRequest(
            String accNo,
            int page,
            int size,
            LocalDate startDate,
            LocalDate endDate) {

        validateAccountNumber(accNo);

        if (page < 0) {
            throw new IllegalArgumentException(
                    "Page number must be >= 0");
        }

        if (size < 1 || size > 100) {
            throw new IllegalArgumentException(
                    "Page size must be between 1 and 100");
        }

        if ((startDate == null) != (endDate == null)) {
            throw new IllegalArgumentException(
                    "Both start date and end date must be provided");
        }

        if (startDate != null && endDate.isBefore(startDate)) {
            throw new IllegalArgumentException(
                    "End date cannot be before start date");
        }
    }

    private void checkMinimumBalance(
            AccountType type,
            BigDecimal newBalance) {

        if (type == AccountType.SAVINGS &&
                newBalance.compareTo(minSavings) < 0) {

            throw new MinimumBalanceViolationException(
                    "Minimum savings balance of ₹" +
                            minSavings + " must be maintained");
        }

        if (type == AccountType.CURRENT &&
                newBalance.compareTo(minCurrent) < 0) {

            throw new MinimumBalanceViolationException(
                    "Minimum current balance of ₹" +
                            minCurrent + " must be maintained");
        }
    }

    private void assertOwnership(
            String accNo,
            Long authUserId) {

        validateAccountNumber(accNo);
        validateUserId(authUserId);

        boolean owns =
                accountRepository.existsByAccountNumberAndAuthUserId(
                        accNo,
                        authUserId
                );

        if (!owns) {
            throw new UnauthorizedAccountAccessException(
                    "Account does not belong to authenticated user");
        }
    }

    private void assertAccountOwner(
            Account account,
            Long authUserId) {

        validateUserId(authUserId);

        if (account.getAuthUserId() == null ||
                !account.getAuthUserId().equals(authUserId)) {

            throw new UnauthorizedAccountAccessException(
                    "Account does not belong to authenticated user");
        }
    }

    // ============================================================
    // REDIS CACHE HELPERS
    // ============================================================

    private String balanceCacheKey(String accNo) {
        return "account:" + accNo + ":balance";
    }

    private String availableBalanceCacheKey(String accNo) {
        return "account:" + accNo + ":available_balance";
    }

    /*
     * Cache changes happen after the database transaction commits.
     * This prevents Redis from being updated with a value from a
     * transaction that later rolls back.
     */
    private void evictBalanceCacheAfterCommit(String accNo) {

        runAfterCommit(() -> {
            try {
                redisTemplate.delete(balanceCacheKey(accNo));
                redisTemplate.delete(availableBalanceCacheKey(accNo));
            } catch (Exception ex) {
                log.error(
                        "Failed to evict account cache for {}",
                        accNo,
                        ex
                );
            }
        });
    }

    private void cacheBalanceAfterCommit(
            String accNo,
            BigDecimal balance) {

        runAfterCommit(() -> {
            try {
                redisTemplate.opsForValue().set(
                        balanceCacheKey(accNo),
                        balance,
                        CACHE_TTL_MINUTES,
                        TimeUnit.MINUTES
                );
            } catch (Exception ex) {
                log.warn("Failed to cache balance for {}", accNo, ex);
            }
        });
    }

    private void cacheAvailableBalanceAfterCommit(
            String accNo,
            BigDecimal availableBalance) {

        runAfterCommit(() -> {
            try {
                redisTemplate.opsForValue().set(
                        availableBalanceCacheKey(accNo),
                        availableBalance,
                        CACHE_TTL_MINUTES,
                        TimeUnit.MINUTES
                );
            } catch (Exception ex) {
                log.warn(
                        "Failed to cache available balance for {}",
                        accNo,
                        ex
                );
            }
        });
    }

    private void runAfterCommit(Runnable action) {

        if (TransactionSynchronizationManager.isSynchronizationActive()) {

            TransactionSynchronizationManager.registerSynchronization(
                    new TransactionSynchronization() {

                        @Override
                        public void afterCommit() {
                            action.run();
                        }
                    }
            );

        } else {
            action.run();
        }
    }

    // ============================================================
    // OUTBOX
    // ============================================================

    private void saveToOutbox(
            Object event,
            String accountNumber,
            String topic) {

        try {
            String payload =
                    objectMapper.writeValueAsString(event);

            AccountOutboxEvent outbox =
                    new AccountOutboxEvent();

            outbox.setEventId(UUID.randomUUID().toString());
            outbox.setAccountNumber(accountNumber);
            outbox.setTopic(topic);
            outbox.setPayload(payload);
            outbox.setStatus(OutboxStatus.PENDING);
            outbox.setCreatedAt(LocalDateTime.now());

            accountOutboxRepository.save(outbox);

        } catch (JsonProcessingException ex) {

            throw new IllegalStateException(
                    "Unable to serialize account outbox event",
                    ex
            );
        }
    }

    // ============================================================
    // LEDGER JOURNAL INTEGRATION
    // ============================================================

    /*
     * IMPORTANT:
     * This method retains your current synchronous LedgerClient call
     * so that it matches your existing project dependencies.
     *
     * A production distributed system should normally publish a
     * journal command through a transactional outbox and let an
     * idempotent consumer call the Ledger service.
     */
    void postJournalEntry(
            String txnRef,
            String postingIdentity,
            String eventType,
            List<JournalLineRequest> lines,
            String description,
            String correlationId,
            Long authUserId) {

        try {
            JournalEntryRequest request =
                    JournalEntryRequest.builder()
                            .txnRef(txnRef)
                            .postingIdentity(postingIdentity)
                            .eventType(eventType)
                            .accountingDate(LocalDate.now())
                            .currency("INR")
                            .description(description)
                            .correlationId(correlationId)
                            .sourceService("account-service")
                            .lines(lines)
                            .build();

            ledgerClient.postJournalEntry(request);

            log.info(
                    "Ledger journal posted: txnRef={}, postingIdentity={}",
                    txnRef,
                    postingIdentity
            );

        } catch (Exception ex) {

            log.error(
                    "Ledger posting failed for txnRef={}",
                    txnRef,
                    ex
            );

            throw new IllegalStateException(
                    "Ledger posting failed",
                    ex
            );
        }
    }

    public void postInitialFundingJournal(
            String accNo,
            BigDecimal amount,
            String txnRef,
            Long authUserId) {

        List<JournalLineRequest> lines = List.of(

                JournalLineRequest.builder()
                        .accountCode("1000")
                        .direction(
                                JournalLineRequest.JournalLineDirection.DEBIT)
                        .amount(amount)
                        .customerAccountNumber(accNo)
                        .description("Cash received for account opening")
                        .build(),

                JournalLineRequest.builder()
                        .accountCode("2000-" + accNo)
                        .direction(
                                JournalLineRequest.JournalLineDirection.CREDIT)
                        .amount(amount)
                        .customerAccountNumber(accNo)
                        .description("Customer deposit liability created")
                        .build()
        );

        postJournalEntry(
                txnRef,
                txnRef + "_FUND",
                "DEPOSIT",
                lines,
                "Initial account funding for " + accNo,
                txnRef,
                authUserId
        );
    }

    public void postDepositJournal(
            String accNo,
            BigDecimal amount,
            String txnRef,
            Long authUserId) {

        List<JournalLineRequest> lines = List.of(

                JournalLineRequest.builder()
                        .accountCode("1000")
                        .direction(
                                JournalLineRequest.JournalLineDirection.DEBIT)
                        .amount(amount)
                        .customerAccountNumber(accNo)
                        .description("Cash deposit received")
                        .build(),

                JournalLineRequest.builder()
                        .accountCode("2000-" + accNo)
                        .direction(
                                JournalLineRequest.JournalLineDirection.CREDIT)
                        .amount(amount)
                        .customerAccountNumber(accNo)
                        .description("Customer deposit liability increased")
                        .build()
        );

        postJournalEntry(
                txnRef,
                txnRef + "_DEPOSIT",
                "DEPOSIT",
                lines,
                "Customer cash deposit for " + accNo,
                txnRef,
                authUserId
        );
    }

    public void postWithdrawalJournal(
            String accNo,
            BigDecimal amount,
            String txnRef,
            Long authUserId) {

        List<JournalLineRequest> lines = List.of(

                JournalLineRequest.builder()
                        .accountCode("2000-" + accNo)
                        .direction(
                                JournalLineRequest.JournalLineDirection.DEBIT)
                        .amount(amount)
                        .customerAccountNumber(accNo)
                        .description("Customer withdrawal - liability reduced")
                        .build(),

                JournalLineRequest.builder()
                        .accountCode("1000")
                        .direction(
                                JournalLineRequest.JournalLineDirection.CREDIT)
                        .amount(amount)
                        .customerAccountNumber(accNo)
                        .description("Cash paid out")
                        .build()
        );

        postJournalEntry(
                txnRef,
                txnRef + "_WITHDRAWAL",
                "WITHDRAWAL",
                lines,
                "Customer cash withdrawal for " + accNo,
                txnRef,
                authUserId
        );
    }

    public void postTransferDebitJournal(
            String fromAcc,
            String toAcc,
            BigDecimal amount,
            String txnRef,
            Long authUserId) {

        List<JournalLineRequest> lines = List.of(

                JournalLineRequest.builder()
                        .accountCode("2000-" + fromAcc)
                        .direction(
                                JournalLineRequest.JournalLineDirection.DEBIT)
                        .amount(amount)
                        .customerAccountNumber(fromAcc)
                        .description("Transfer debit - source liability reduced")
                        .build(),

                JournalLineRequest.builder()
                        .accountCode("2900")
                        .direction(
                                JournalLineRequest.JournalLineDirection.CREDIT)
                        .amount(amount)
                        .customerAccountNumber(fromAcc)
                        .description(
                                "Transfer clearing - funds held for " + toAcc)
                        .build()
        );

        postJournalEntry(
                txnRef,
                txnRef + "_DEBIT",
                "TRANSFER_DEBIT",
                lines,
                "Transfer debit from " + fromAcc + " to " + toAcc,
                txnRef,
                authUserId
        );
    }

    public void postTransferCreditJournal(
            String fromAcc,
            String toAcc,
            BigDecimal amount,
            String txnRef,
            Long authUserId) {

        List<JournalLineRequest> lines = List.of(

                JournalLineRequest.builder()
                        .accountCode("2900")
                        .direction(
                                JournalLineRequest.JournalLineDirection.DEBIT)
                        .amount(amount)
                        .customerAccountNumber(toAcc)
                        .description("Transfer clearing - funds released")
                        .build(),

                JournalLineRequest.builder()
                        .accountCode("2000-" + toAcc)
                        .direction(
                                JournalLineRequest.JournalLineDirection.CREDIT)
                        .amount(amount)
                        .customerAccountNumber(toAcc)
                        .description("Transfer credit - destination liability increased")
                        .build()
        );

        postJournalEntry(
                txnRef,
                txnRef + "_CREDIT",
                "TRANSFER_CREDIT",
                lines,
                "Transfer credit from " + fromAcc + " to " + toAcc,
                txnRef,
                authUserId
        );
    }

    public void postTransferReversalJournal(
            String fromAcc,
            String toAcc,
            BigDecimal amount,
            String txnRef,
            Long authUserId) {

        List<JournalLineRequest> lines = List.of(

                JournalLineRequest.builder()
                        .accountCode("2900")
                        .direction(
                                JournalLineRequest.JournalLineDirection.DEBIT)
                        .amount(amount)
                        .customerAccountNumber(fromAcc)
                        .description("Transfer reversal - clearing reduced")
                        .build(),

                JournalLineRequest.builder()
                        .accountCode("2000-" + fromAcc)
                        .direction(
                                JournalLineRequest.JournalLineDirection.CREDIT)
                        .amount(amount)
                        .customerAccountNumber(fromAcc)
                        .description("Transfer reversal - source liability restored")
                        .build()
        );

        postJournalEntry(
                txnRef,
                txnRef + "_REVERSAL",
                "REVERSAL",
                lines,
                "Transfer reversal from " + toAcc + " to " + fromAcc,
                txnRef,
                authUserId
        );
    }

    // ============================================================
    // ACCOUNT CLOSURE
    // ============================================================

    @PreAuthorize("hasPermission('ACCOUNT', 'CLOSE')")
    @Transactional
    public void closeAccount(
            String accNo,
            CloseAccountRequest request,
            Long authUserId) {

        validateAccountNumber(accNo);
        validateUserId(authUserId);

        if (request == null) {
            throw new IllegalArgumentException(
                    "Account closure request is required");
        }

        Account account = accountRepository
                .findByAccountNumberWithLock(accNo)
                .orElseThrow(() ->
                        new AccountNotFoundException(
                                "Account not found: " + accNo));

        assertAccountOwner(account, authUserId);

        if (account.getStatus() == AccountStatus.CLOSED) {
            throw new AccountClosureException(
                    "Account is already closed: " + accNo);
        }

        if (account.getStatus() == AccountStatus.CLOSURE_PENDING) {
            throw new AccountClosureException(
                    "Account closure is already in progress: " + accNo);
        }

        if (account.getBalance().compareTo(BigDecimal.ZERO) != 0) {
            throw new AccountClosureException(
                    "Cannot close account with non-zero balance");
        }

        if (account.getAvailableBalance().compareTo(BigDecimal.ZERO) != 0) {
            throw new AccountClosureException(
                    "Cannot close account with non-zero available balance");
        }

        BigDecimal activeHolds =
                holdService.getActiveHoldsSum(accNo);

        if (activeHolds == null ||
                activeHolds.compareTo(BigDecimal.ZERO) > 0) {

            throw new AccountClosureException(
                    "Cannot close account while active holds exist");
        }

        /*
         * Recent statements are not proof of pending transactions.
         * A proper implementation must check the transaction/Saga
         * service for pending transfers and reversals before closure.
         */

        String closureTxnRef =
                "CLOSURE_" + UUID.randomUUID();

        account.setStatus(AccountStatus.CLOSURE_PENDING);
        accountRepository.save(account);

        /*
         * Do not post a zero-value journal entry.
         * Account closure with a zero balance is an account lifecycle
         * event, not a financial posting.
         */

        account.setStatus(AccountStatus.CLOSED);
        accountRepository.save(account);

        saveToOutbox(
                new AccountEvent(
                        AccountEventType.ACCOUNT_CLOSED,
                        accNo,
                        null,
                        BigDecimal.ZERO,
                        closureTxnRef
                ),
                accNo,
                ACCOUNT_EVENTS_TOPIC
        );

        evictBalanceCacheAfterCommit(accNo);

        log.info(
                "Account closed: accountNumber={}, userId={}, reason={}",
                accNo,
                authUserId,
                request.getClosureReason()
        );
    }
}
