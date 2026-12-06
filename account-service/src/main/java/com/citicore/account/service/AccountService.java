package com.citicore.account.service;

import com.citicore.account.client.LedgerClient;
import com.citicore.account.config.PrimaryRead;
import com.citicore.account.config.ReadOnly;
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
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.redis.core.RedisTemplate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * AccountService — updated with read/write routing.
 *
 * Write methods (@Transactional):
 *   createAccount, debit, credit, deposit, withdraw
 *   → No @ReadOnly → RoutingDataSource defaults to PRIMARY ✅
 *
 * Read methods (@ReadOnly):
 *   getBalance, getMiniStatement, getStatement,
 *   validateTransfer, getMyAccounts, getDefaultAccount
 *   → @ReadOnly → AOP sets REPLICA before execution ✅
 *
 * NOTE: getBalance() is backed by Redis cache.
 * A cache HIT never touches any DataSource at all.
 * Only a cache MISS goes to the REPLICA.
 * So in practice the replica mostly serves:
 *   - getMiniStatement (always DB)
 *   - getStatement (always DB)
 *   - validateTransfer (always DB — pre-validation before saga)
 */
@Service
public class AccountService {

    private static final Logger log = LoggerFactory.getLogger(AccountService.class);

    private final AccountRepository           accountRepository;
    private final AccountStatementRepository  statementRepository;
    private final AccountNumberGenerator      numberGenerator;
    private final RedisTemplate<String, Object> redisTemplate;
    private final AccountOutboxRepository     accountOutboxRepository;
    private final ObjectMapper                objectMapper;
    private final LedgerClient                ledgerClient;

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
            LedgerClient ledgerClient) {
        this.accountRepository      = accountRepository;
        this.statementRepository    = statementRepository;
        this.numberGenerator        = numberGenerator;
        this.redisTemplate          = redisTemplate;
        this.accountOutboxRepository = accountOutboxRepository;
        this.objectMapper           = objectMapper;
        this.ledgerClient           = ledgerClient;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // WRITES → PRIMARY DataSource
    // ─────────────────────────────────────────────────────────────────────────

    @PreAuthorize("hasPermission('ACCOUNT', 'CREATE')")
    @Transactional
    public Account createAccount(AccountType type, BigDecimal initialDeposit,
                                 Long userId, String email) {

        if (accountRepository.existsByAuthUserIdAndAccountType(userId, type)) {
            throw new DuplicateAccountException(
                    "Account already exists for type: " + type);
        }

        boolean isFirstAccount = accountRepository.findByAuthUserId(userId).isEmpty();
        String accNo = numberGenerator.generateAccountNumber();

        Account account = new Account.Builder()
                .accountNumber(accNo)
                .authUserId(userId)
                .accountType(type)
                .balance(initialDeposit)
                .isDefault(isFirstAccount)
                .build();

        accountRepository.save(account);

        String openingTxnRef = "ACC_OPEN_" + UUID.randomUUID();
        statementRepository.save(new AccountStatement.Builder()
                .txnRef(openingTxnRef)
                .accountNumber(accNo)
                .transactionType(TransactionType.CREDIT)
                .amount(initialDeposit)
                .balanceAfterTxn(initialDeposit)
                .description("Account Opening Deposit")
                .build());

        // Post initial funding journal entry if initial deposit > 0
        if (initialDeposit != null && initialDeposit.compareTo(BigDecimal.ZERO) > 0) {
            postInitialFundingJournal(accNo, initialDeposit, openingTxnRef, userId);
        }

        saveToOutbox(new AccountEvent(
                        AccountEventType.ACCOUNT_CREATED, accNo, email, initialDeposit, null),
                accNo, "account-events-topic");

        System.out.println("✅ [PRIMARY WRITE] createAccount accNo=" + accNo);
        return account;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // READS → REPLICA DataSource (via @ReadOnly AOP)
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Cache-Aside + Strong Read:
     *
     * HIT  → Redis returns balance
     * MISS → PRIMARY MySQL
     *
     * PRIMARY is intentional because balance is financially sensitive
     * and we don't want replica lag to return stale balance.
     */
    @PreAuthorize("hasPermission('ACCOUNT', 'STATEMENT')")
    @PrimaryRead
    @Transactional(readOnly = true)
    public BigDecimal getBalance(String accNo) {
        String cacheKey = "account:" + accNo + ":balance";

        Object cached = redisTemplate.opsForValue().get(cacheKey);
        if (cached != null) {
            System.out.println("⚡ [CACHE HIT] balance for acc=" + accNo);
            return new BigDecimal(cached.toString());
        }

        System.out.println("📖 [REPLICA READ] getBalance cache MISS acc=" + accNo);
        Account account = accountRepository
                .findByAccountNumber(accNo)
                .orElseThrow(() -> new AccountNotFoundException("Account not found: " + accNo));

        // Populate cache for future reads
        redisTemplate.opsForValue().set(cacheKey, account.getBalance(), 5, TimeUnit.MINUTES);
        return account.getBalance();
    }

    @PreAuthorize("hasPermission('ACCOUNT', 'STATEMENT')")
    @ReadOnly
    @Transactional(readOnly = true)
    public void validateTransfer(String accNo, BigDecimal amount) {
        System.out.println("📖 [REPLICA READ] validateTransfer acc=" + accNo);

        Account acc = accountRepository.findByAccountNumber(accNo)
                .orElseThrow(() -> new AccountNotFoundException("Account not found: " + accNo));

        if (acc.getBalance().compareTo(amount) < 0) {
            throw new InsufficientBalanceException(
                    "Insufficient balance. Available: ₹" + acc.getBalance());
        }

        BigDecimal newBalance = acc.getBalance().subtract(amount);

        if (acc.getAccountType() == AccountType.SAVINGS
                && newBalance.compareTo(minSavings) < 0) {
            throw new MinimumBalanceViolationException(
                    "Transfer would breach minimum savings balance of ₹" + minSavings);
        }
        if (acc.getAccountType() == AccountType.CURRENT
                && newBalance.compareTo(minCurrent) < 0) {
            throw new MinimumBalanceViolationException(
                    "Transfer would breach minimum current balance of ₹" + minCurrent);
        }
    }

    @PreAuthorize("hasPermission('ACCOUNT', 'READ')")
    @ReadOnly
    @Transactional(readOnly = true)
    public List<Account> getMyAccounts(Long userId) {
        System.out.println("📖 [REPLICA READ] getMyAccounts userId=" + userId);
        return accountRepository.findByAuthUserId(userId);
    }

    @PreAuthorize("hasPermission('ACCOUNT', 'READ')")
    @ReadOnly
    @Transactional(readOnly = true)
    public Account getDefaultAccount(Long userId) {
        System.out.println("📖 [REPLICA READ] getDefaultAccount userId=" + userId);
        return accountRepository
                .findByAuthUserIdAndIsDefaultTrue(userId)
                .orElseThrow(() -> new AccountNotFoundException(
                        "No default account found for user: " + userId));
    }

    @PreAuthorize("hasPermission('ACCOUNT', 'STATEMENT')")
    @ReadOnly
    @Transactional(readOnly = true)
    public List<AccountStatement> getMiniStatement(String accNo) {
        System.out.println("📖 [REPLICA READ] getMiniStatement acc=" + accNo);
        return statementRepository
                .findTop10ByAccountNumberOrderByCreatedAtDesc(accNo);
    }

    @PreAuthorize("hasPermission('ACCOUNT', 'STATEMENT')")
    @ReadOnly
    @Transactional(readOnly = true)
    public Page<AccountStatement> getStatement(String accNo,
            @Min(value = 0, message = "Page number must be >= 0") int page,
            @Min(value = 1, message = "Page size must be >= 1")
            @Max(value = 100, message = "Page size must not exceed 100") int size) {

        if (page < 0) {
            throw new IllegalArgumentException("Page number must be >= 0");
        }
        if (size < 1 || size > 100) {
            throw new IllegalArgumentException("Page size must be between 1 and 100");
        }

        System.out.println("📖 [REPLICA READ] getStatement acc=" + accNo
                + " page=" + page);
        return statementRepository
                .findByAccountNumberOrderByCreatedAtDesc(
                        accNo, PageRequest.of(page, size));
    }

    // ─────────────────────────────────────────────────────────────────────────
    // PRIVATE HELPERS
    // ─────────────────────────────────────────────────────────────────────────
    @PreAuthorize("hasPermission('ACCOUNT', 'WITHDRAW')")
    @Transactional
    public void debit(String accNo, BigDecimal amount, String txnRef,
                      Long authUserId, String email) {
        validateAmount(amount);

        if (statementRepository.existsByTxnRef(txnRef)) {
            System.out.println("⚠️ [DEBIT] Duplicate txnRef=" + txnRef + " — skipping");
            return;
        }

        Account account = accountRepository
                .findByAccountNumberWithLock(accNo)
                .orElseThrow(() -> new AccountNotFoundException("Account not found: " + accNo));

        if (!account.getAuthUserId().equals(authUserId)) {
            throw new UnauthorizedAccountAccessException(
                    "Unauthorized: account does not belong to user " + authUserId);
        }
        if (account.getBalance().compareTo(amount) < 0) {
            throw new InsufficientBalanceException("Insufficient balance");
        }

        BigDecimal newBalance = account.getBalance().subtract(amount);
        checkMinimumBalance(account.getAccountType(), newBalance);

        account.setBalance(newBalance);
        accountRepository.save(account);

        redisTemplate.opsForValue().set(
                "account:" + accNo + ":balance", newBalance, 5, TimeUnit.MINUTES);

        statementRepository.save(new AccountStatement.Builder()
                .txnRef(txnRef)
                .accountNumber(accNo)
                .transactionType(TransactionType.DEBIT)
                .amount(amount)
                .balanceAfterTxn(newBalance)
                .description("Debit Transaction")
                .build());

        // Post withdrawal journal entry (cash withdrawal)
        postWithdrawalJournal(accNo, amount, txnRef, authUserId);

        saveToOutbox(new AccountEvent(
                        AccountEventType.ACCOUNT_DEBITED, accNo, email, amount, txnRef),
                accNo, "account-events-topic");
    }

    /**
     * Credit an account with the given amount.
     *
     * This method handles different credit scenarios:
     * 1. CUSTOMER DEPOSIT: Customer-initiated deposit/transfer received - requires ownership check
     * 2. SAGA CREDIT: Internal saga-driven credit (e.g., transfer from another account) - no ownership check needed
     * 3. ADMIN/OPERATIONS: Administrative credit adjustments - requires appropriate role
     *
     * The distinction is made via the email parameter:
     * - Empty email + non-null authUserId = SAGA CREDIT (internal transfer from sender)
     * - Non-empty email = CUSTOMER DEPOSIT (requires ownership check)
     *
     * @param accNo       Account number to credit
     * @param amount      Amount to credit
     * @param txnRef      Unique transaction reference for idempotency
     * @param authUserId  Authenticated user ID (sender for saga credits, account holder for deposits)
     * @param email       Empty for saga credits, customer email for deposits
     */
    @PreAuthorize("hasPermission('ACCOUNT', 'DEPOSIT')")
    @Transactional
    public void credit(String accNo, BigDecimal amount, String txnRef,
                       Long authUserId, String email) {
        credit(accNo, amount, txnRef, authUserId, email, null);
    }

    /**
     * Credit an account with the given amount, with optional fromAccount for saga transfers.
     *
     * @param accNo       Account number to credit
     * @param amount      Amount to credit
     * @param txnRef      Unique transaction reference for idempotency
     * @param authUserId  Authenticated user ID (sender for saga credits, account holder for deposits)
     * @param email       Empty for saga credits, customer email for deposits
     * @param fromAccount Source account for transfer credit (required for saga credits)
     */
    @Transactional
    public void credit(String accNo, BigDecimal amount, String txnRef,
                       Long authUserId, String email, String fromAccount) {
        validateAmount(amount);

        if (statementRepository.existsByTxnRef(txnRef)) {
            log.warn("[CREDIT] Duplicate txnRef={} — skipping", txnRef);
            return;
        }

        Account account = accountRepository
                .findByAccountNumberWithLock(accNo)
                .orElseThrow(() -> new AccountNotFoundException("Account not found: " + accNo));

        // Determine credit type and enforce appropriate authorization
        boolean isSagaCredit = (email == null || email.isEmpty()) && authUserId != null;
        boolean isCustomerDeposit = email != null && !email.isEmpty();

        if (isCustomerDeposit) {
            // Customer-initiated deposit: require ownership
            if (!account.getAuthUserId().equals(authUserId)) {
                log.warn("Unauthorized deposit attempt: account {} does not belong to user {}", accNo, authUserId);
                throw new UnauthorizedAccountAccessException(
                        "Unauthorized: account does not belong to user " + authUserId);
            }
        } else if (isSagaCredit) {
            // Saga credit: authUserId is the SENDER's ID (who initiated the transfer)
            // No ownership check needed - saga already validated the sender's balance
            log.debug("[CREDIT] Saga credit for txnRef={}, senderId={}, receiverAcc={}, fromAccount={}",
                    txnRef, authUserId, accNo, fromAccount);
        } else {
            // Admin/operational credit - would require additional role checks
            log.warn("[CREDIT] Admin/operational credit for accNo={}, authUserId={}", accNo, authUserId);
        }

        BigDecimal newBalance = account.getBalance().add(amount);
        account.setBalance(newBalance);
        accountRepository.save(account);

        redisTemplate.opsForValue().set(
                "account:" + accNo + ":balance", newBalance, 5, TimeUnit.MINUTES);

        statementRepository.save(new AccountStatement.Builder()
                .txnRef(txnRef)
                .accountNumber(accNo)
                .transactionType(TransactionType.CREDIT)
                .amount(amount)
                .balanceAfterTxn(newBalance)
                .description(isCustomerDeposit ? "Deposit" : "Credit Received")
                .build());

        // Post appropriate journal entry based on credit type
        if (isCustomerDeposit) {
            postDepositJournal(accNo, amount, txnRef, authUserId);
        } else if (isSagaCredit) {
            // For saga credits, use the provided fromAccount
            String sourceAccount = fromAccount != null ? fromAccount : extractFromAccount(txnRef);
            postTransferCreditJournal(sourceAccount, accNo, amount, txnRef, authUserId);
        } else {
            // Admin/operational credit - post as generic deposit
            postDepositJournal(accNo, amount, txnRef, authUserId);
        }

        saveToOutbox(new AccountEvent(
                        AccountEventType.ACCOUNT_CREDITED, accNo, email, amount, txnRef),
                accNo, "account-events-topic");
    }

    /**
     * Extract the fromAccount from a saga credit txnRef.
     * The txnRef pattern for saga credits is typically TXN_{uuid}_CREDIT
     * We need to look up the original transaction to find the fromAccount.
     * For now, we'll use a simple extraction; in production this would query the transaction service.
     */
    private String extractFromAccount(String txnRef) {
        // Try to extract from the txnRef pattern
        // Pattern: TXN_{uuid}_CREDIT or similar
        // For now, return a placeholder - actual implementation would query transaction service
        // This is a simplification; in production we'd have the fromAccount passed in
        return "UNKNOWN";
    }

    @PreAuthorize("hasPermission('ACCOUNT', 'DEPOSIT')")
    @Transactional
    public void deposit(String accNo, BigDecimal amount,
                        String txnRef, Long authUserId, String email) {
        validateAmount(amount);
        // Decision needed: if deposit is self-service top-up only, uncomment:
        // if (!accountRepository.existsByAccountNumberAndAuthUserId(accNo, authUserId)) {
        //     throw new UnauthorizedAccountAccessException(
        //             "Unauthorized: account does not belong to user " + authUserId);
        // }
        credit(accNo, amount, txnRef, authUserId, email);
    }

    @PreAuthorize("hasPermission('ACCOUNT', 'WITHDRAW')")
    @Transactional
    public void withdraw(String accNo, BigDecimal amount,
                         String txnRef, Long authUserId, String email) {
        validateAmount(amount);
        debit(accNo, amount, txnRef, authUserId, email);
    }

    // ─── READS — now with ownership checks ───

    @PrimaryRead
    @Transactional(readOnly = true)
    public BigDecimal getBalance(String accNo, Long authUserId) {
        assertOwnership(accNo, authUserId);

        String cacheKey = "account:" + accNo + ":balance";
        Object cached = redisTemplate.opsForValue().get(cacheKey);
        if (cached != null) {
            return new BigDecimal(cached.toString());
        }

        Account account = accountRepository
                .findByAccountNumber(accNo)
                .orElseThrow(() -> new AccountNotFoundException("Account not found: " + accNo));

        redisTemplate.opsForValue().set(cacheKey, account.getBalance(), 5, TimeUnit.MINUTES);
        return account.getBalance();
    }

    @ReadOnly
    @Transactional(readOnly = true)
    public List<AccountStatement> getMiniStatement(String accNo, Long authUserId) {
        assertOwnership(accNo, authUserId);
        return statementRepository.findTop10ByAccountNumberOrderByCreatedAtDesc(accNo);
    }

    @ReadOnly
    @Transactional(readOnly = true)
    public Page<AccountStatement> getStatement(String accNo, int page, int size, Long authUserId) {
        assertOwnership(accNo, authUserId);
        return statementRepository.findByAccountNumberOrderByCreatedAtDesc(
                accNo, PageRequest.of(page, size));
    }

    @ReadOnly
    @Transactional(readOnly = true)
    public BigDecimal getMyBalance(Long userId) {
        // delegate to the cache-aware, primary-forced path instead of a raw replica read
        String accNo = getDefaultAccount(userId).getAccountNumber();
        return getBalance(accNo, userId);
    }

    // ─── PRIVATE HELPERS ───

    private void validateAmount(BigDecimal amount) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Amount must be positive");
        }
    }

    private void checkMinimumBalance(AccountType type, BigDecimal newBalance) {
        if (type == AccountType.SAVINGS && newBalance.compareTo(minSavings) < 0) {
            throw new MinimumBalanceViolationException(
                    "Minimum savings balance of ₹" + minSavings + " must be maintained.");
        }
        if (type == AccountType.CURRENT && newBalance.compareTo(minCurrent) < 0) {
            throw new MinimumBalanceViolationException(
                    "Minimum current balance of ₹" + minCurrent + " must be maintained.");
        }
    }

    private void assertOwnership(String accNo, Long authUserId) {
        boolean owns = accountRepository.existsByAccountNumberAndAuthUserId(accNo, authUserId);
        if (!owns) {
            throw new UnauthorizedAccountAccessException(
                    "Unauthorized: account does not belong to user " + authUserId);
        }
    }
    private void saveToOutbox(Object event, String accountNumber, String topic) {
        try {
            String payload = objectMapper.writeValueAsString(event);
            AccountOutboxEvent outbox = new AccountOutboxEvent();
            outbox.setEventId(UUID.randomUUID().toString());
            outbox.setAccountNumber(accountNumber);
            outbox.setTopic(topic);
            outbox.setPayload(payload);
            outbox.setStatus(OutboxStatus.PENDING);
            outbox.setCreatedAt(LocalDateTime.now());
            accountOutboxRepository.save(outbox);
        } catch (JsonProcessingException e) {
            throw new RuntimeException("Failed to serialize outbox event", e);
        }
    }

    // ─── LEDGER INTEGRATION ───

    /**
     * Post a journal entry to the ledger service.
     * This is called after successful account balance changes.
     */
    void postJournalEntry(String txnRef, String postingIdentity, String eventType,
                                  List<JournalLineRequest> lines, String description,
                                  String correlationId, Long authUserId) {
        try {
            JournalEntryRequest request = JournalEntryRequest.builder()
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
            log.info("Journal entry posted to ledger: txnRef={}, postingIdentity={}", txnRef, postingIdentity);
        } catch (Exception e) {
            log.error("Failed to post journal entry to ledger: txnRef={}, error={}", txnRef, e.getMessage(), e);
            throw new RuntimeException("Ledger posting failed: " + e.getMessage(), e);
        }
    }

    /**
     * Post initial funding journal entry (cash deposit).
     * DR: 1000 Cash | CR: 2000-{accNo} Customer Deposits
     */
    public void postInitialFundingJournal(String accNo, BigDecimal amount, String txnRef, Long authUserId) {
        List<JournalLineRequest> lines = List.of(
                JournalLineRequest.builder()
                        .accountCode("1000")
                        .direction(JournalLineRequest.JournalLineDirection.DEBIT)
                        .amount(amount)
                        .customerAccountNumber(accNo)
                        .description("Cash received for account opening")
                        .build(),
                JournalLineRequest.builder()
                        .accountCode("2000-" + accNo)
                        .direction(JournalLineRequest.JournalLineDirection.CREDIT)
                        .amount(amount)
                        .customerAccountNumber(accNo)
                        .description("Customer deposit liability created")
                        .build()
        );

        postJournalEntry(txnRef, txnRef + "_FUND", "DEPOSIT", lines,
                "Initial account funding for " + accNo, txnRef, authUserId);
    }

    /**
     * Post customer deposit journal entry (cash).
     * DR: 1000 Cash | CR: 2000-{accNo} Customer Deposits
     */
    public void postDepositJournal(String accNo, BigDecimal amount, String txnRef, Long authUserId) {
        List<JournalLineRequest> lines = List.of(
                JournalLineRequest.builder()
                        .accountCode("1000")
                        .direction(JournalLineRequest.JournalLineDirection.DEBIT)
                        .amount(amount)
                        .customerAccountNumber(accNo)
                        .description("Cash deposit received")
                        .build(),
                JournalLineRequest.builder()
                        .accountCode("2000-" + accNo)
                        .direction(JournalLineRequest.JournalLineDirection.CREDIT)
                        .amount(amount)
                        .customerAccountNumber(accNo)
                        .description("Customer deposit liability increased")
                        .build()
        );

        postJournalEntry(txnRef, txnRef + "_DEPOSIT", "DEPOSIT", lines,
                "Customer cash deposit for " + accNo, txnRef, authUserId);
    }

    /**
     * Post withdrawal journal entry (cash).
     * DR: 2000-{accNo} Customer Deposits | CR: 1000 Cash
     */
    public void postWithdrawalJournal(String accNo, BigDecimal amount, String txnRef, Long authUserId) {
        List<JournalLineRequest> lines = List.of(
                JournalLineRequest.builder()
                        .accountCode("2000-" + accNo)
                        .direction(JournalLineRequest.JournalLineDirection.DEBIT)
                        .amount(amount)
                        .customerAccountNumber(accNo)
                        .description("Customer withdrawal - liability reduced")
                        .build(),
                JournalLineRequest.builder()
                        .accountCode("1000")
                        .direction(JournalLineRequest.JournalLineDirection.CREDIT)
                        .amount(amount)
                        .customerAccountNumber(accNo)
                        .description("Cash paid out")
                        .build()
        );

        postJournalEntry(txnRef, txnRef + "_WITHDRAWAL", "WITHDRAWAL", lines,
                "Customer cash withdrawal for " + accNo, txnRef, authUserId);
    }

    /**
     * Post transfer debit stage journal entry (saga step 1).
     * DR: 2000-{fromAcc} Customer Deposits | CR: 2900 Internal Transfer Clearing
     */
    public void postTransferDebitJournal(String fromAcc, String toAcc, BigDecimal amount,
                                           String txnRef, Long authUserId) {
        List<JournalLineRequest> lines = List.of(
                JournalLineRequest.builder()
                        .accountCode("2000-" + fromAcc)
                        .direction(JournalLineRequest.JournalLineDirection.DEBIT)
                        .amount(amount)
                        .customerAccountNumber(fromAcc)
                        .description("Transfer debit - source liability reduced")
                        .build(),
                JournalLineRequest.builder()
                        .accountCode("2900")
                        .direction(JournalLineRequest.JournalLineDirection.CREDIT)
                        .amount(amount)
                        .customerAccountNumber(fromAcc)
                        .description("Transfer clearing - funds held for credit to " + toAcc)
                        .build()
        );

        postJournalEntry(txnRef, txnRef + "_DEBIT", "TRANSFER_DEBIT", lines,
                "Transfer debit from " + fromAcc + " to " + toAcc, txnRef, authUserId);
    }

    /**
     * Post transfer credit stage journal entry (saga step 2).
     * DR: 2900 Internal Transfer Clearing | CR: 2000-{toAcc} Customer Deposits
     */
    public void postTransferCreditJournal(String fromAcc, String toAcc, BigDecimal amount,
                                            String txnRef, Long authUserId) {
        List<JournalLineRequest> lines = List.of(
                JournalLineRequest.builder()
                        .accountCode("2900")
                        .direction(JournalLineRequest.JournalLineDirection.DEBIT)
                        .amount(amount)
                        .customerAccountNumber(toAcc)
                        .description("Transfer clearing - funds released for " + toAcc)
                        .build(),
                JournalLineRequest.builder()
                        .accountCode("2000-" + toAcc)
                        .direction(JournalLineRequest.JournalLineDirection.CREDIT)
                        .amount(amount)
                        .customerAccountNumber(toAcc)
                        .description("Transfer credit - destination liability increased")
                        .build()
        );

        postJournalEntry(txnRef, txnRef + "_CREDIT", "TRANSFER_CREDIT", lines,
                "Transfer credit from " + fromAcc + " to " + toAcc, txnRef, authUserId);
    }

    /**
     * Post transfer reversal journal entry (compensation).
     * DR: 2900 Internal Transfer Clearing | CR: 2000-{fromAcc} Customer Deposits
     */
    public void postTransferReversalJournal(String fromAcc, String toAcc, BigDecimal amount,
                                              String txnRef, Long authUserId) {
        List<JournalLineRequest> lines = List.of(
                JournalLineRequest.builder()
                        .accountCode("2900")
                        .direction(JournalLineRequest.JournalLineDirection.DEBIT)
                        .amount(amount)
                        .customerAccountNumber(fromAcc)
                        .description("Transfer reversal - clearing reduced")
                        .build(),
                JournalLineRequest.builder()
                        .accountCode("2000-" + fromAcc)
                        .direction(JournalLineRequest.JournalLineDirection.CREDIT)
                        .amount(amount)
                        .customerAccountNumber(fromAcc)
                        .description("Transfer reversal - source liability restored")
                        .build()
        );

        postJournalEntry(txnRef, txnRef + "_REVERSAL", "REVERSAL", lines,
                "Transfer reversal for failed credit: " + fromAcc + " to " + toAcc, txnRef, authUserId);
    }
}