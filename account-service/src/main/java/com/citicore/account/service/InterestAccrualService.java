package com.citicore.account.service;

import com.citicore.account.dto.InterestAccrualResponse;
import com.citicore.account.entity.Account;
import com.citicore.account.entity.AccountTier;
import com.citicore.account.entity.AccountType;
import com.citicore.account.entity.InterestAccrual;
import com.citicore.account.exception.AccountNotFoundException;
import com.citicore.account.repository.AccountRepository;
import com.citicore.account.repository.AccountTierRepository;
import com.citicore.account.repository.InterestAccrualRepository;
import com.citicore.ledger.dto.JournalEntryRequest;
import com.citicore.ledger.dto.JournalLineRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class InterestAccrualService {

    private final InterestAccrualRepository accrualRepository;
    private final AccountRepository accountRepository;
    private final AccountTierRepository tierRepository;
    private final AccountService accountService;
    private final AccountHoldService holdService;

    // Daily accrual at 1:00 AM
    @Scheduled(cron = "0 0 1 * * ?")
    @Transactional
    public void runDailyInterestAccrual() {
        LocalDate accrualDate = LocalDate.now().minusDays(1); // Accrue for previous day
        log.info("Starting daily interest accrual for date: {}", accrualDate);

        try {
            List<Account> savingsAccounts = accountRepository.findByAccountTypeAndStatus(
                    com.citicore.account.entity.AccountType.SAVINGS,
                    com.citicore.account.entity.AccountStatus.ACTIVE);

            int accruedCount = 0;
            int skippedCount = 0;
            int errorCount = 0;

            for (Account account : savingsAccounts) {
                try {
                    // Skip if already accrued for this date
                    if (accrualRepository.existsByAccountNumberAndAccrualDate(account.getAccountNumber(), accrualDate)) {
                        skippedCount++;
                        continue;
                    }

                    // Get effective tier for the account
                    AccountTier tier = getEffectiveTierForAccount(account);
                    if (tier == null || tier.getAnnualInterestRate() == null
                            || tier.getAnnualInterestRate().compareTo(java.math.BigDecimal.ZERO) <= 0) {
                        skippedCount++;
                        continue;
                    }

                    // Check minimum balance requirement
                    if (tier.getMinBalance() != null && account.getBalance().compareTo(tier.getMinBalance()) < 0) {
                        log.debug("Account {} below minimum balance for interest: balance={}, min={}",
                                account.getAccountNumber(), account.getBalance(), tier.getMinBalance());
                        skippedCount++;
                        continue;
                    }

                    // Calculate daily interest
                    BigDecimal dailyInterest = calculateDailyInterest(
                            account.getBalance(),
                            tier.getAnnualInterestRate(),
                            accrualDate);

                    if (dailyInterest.compareTo(java.math.BigDecimal.ZERO) <= 0) {
                        skippedCount++;
                        continue;
                    }

                    // Create accrual record
                    InterestAccrual accrual = InterestAccrual.builder()
                            .accountNumber(account.getAccountNumber())
                            .accrualDate(accrualDate)
                            .eligibleBalance(account.getBalance())
                            .annualInterestRate(tier.getAnnualInterestRate())
                            .dayCountBasis(isLeapYear(accrualDate) ? 366 : 365)
                            .accruedInterest(dailyInterest)
                            .status(com.citicore.account.entity.InterestAccrual.AccrualStatus.ACCRUED)
                            .capitalized(false)
                            .build();

                    accrualRepository.save(accrual);
                    accruedCount++;

                    log.debug("Accrued interest for account {}: {}", account.getAccountNumber(), dailyInterest);

                } catch (Exception e) {
                    log.error("Failed to accrue interest for account {}: {}",
                            account.getAccountNumber(), e.getMessage(), e);
                    errorCount++;
                }
            }

            log.info("Daily interest accrual completed for {}: accrued={}, skipped={}, errors={}",
                    accrualDate, accruedCount, skippedCount, errorCount);

        } catch (Exception e) {
            log.error("Daily interest accrual job failed: {}", e.getMessage(), e);
        }
    }

    // Monthly capitalization on 1st of month at 2:00 AM
    @Scheduled(cron = "0 0 2 1 * ?")
    @Transactional
    public void runMonthlyCapitalization() {
        LocalDate capitalizationDate = LocalDate.now().minusDays(1); // Last day of previous month
        log.info("Starting monthly interest capitalization for period ending: {}", capitalizationDate);

        try {
            List<InterestAccrual> pendingAccruals = accrualRepository.findPendingCapitalization(capitalizationDate);

            // Group by account number
            java.util.Map<String, List<InterestAccrual>> accrualsByAccount =
                    pendingAccruals.stream()
                            .collect(java.util.stream.Collectors.groupingBy(
                                    InterestAccrual::getAccountNumber));

            int capitalizedCount = 0;
            int errorCount = 0;

            for (java.util.Map.Entry<String, List<InterestAccrual>> entry : accrualsByAccount.entrySet()) {
                String accountNumber = entry.getKey();
                List<InterestAccrual> accruals = entry.getValue();

                try {
                    // Sum all accrued interest for this account
                    java.math.BigDecimal totalInterest = accruals.stream()
                            .map(InterestAccrual::getAccruedInterest)
                            .reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add);

                    if (totalInterest.compareTo(java.math.BigDecimal.ZERO) <= 0) {
                        // Mark as capitalized with zero interest
                        for (InterestAccrual accrual : accruals) {
                            accrual.setStatus(com.citicore.account.entity.InterestAccrual.AccrualStatus.CAPITALIZED);
                            accrual.setCapitalized(true);
                            accrual.setCapitalizedAt(java.time.LocalDateTime.now());
                            accrual.setCapitalizationRef("CAP_" + UUID.randomUUID().toString().substring(0, 8));
                        }
                        continue;
                    }

                    // Round to 2 decimal places (standard banking practice)
                    BigDecimal roundedInterest = totalInterest.setScale(2, RoundingMode.HALF_UP);

                    // Credit the account
                    String capitalizationRef = "CAP_" + UUID.randomUUID().toString().substring(0, 8);

                    // Credit the account balance
                    Account account = accountRepository.findByAccountNumberWithLock(accruals.get(0).getAccountNumber())
                            .orElseThrow(() -> new AccountNotFoundException("Account not found for capitalization"));

                    account.setBalance(account.getBalance().add(roundedInterest));
                    account.setAvailableBalance(account.getAvailableBalance().add(roundedInterest));
                    accountRepository.save(account);

                    // Post capitalization journal entry
                    // DR: 2000-{accNo} Customer Deposits | CR: 4000 Interest Income
                    postInterestCapitalizationJournal(account.getAccountNumber(), roundedInterest, capitalizationRef);

                    // Update accrual records
                    for (InterestAccrual accrual : accruals) {
                        accrual.setStatus(com.citicore.account.entity.InterestAccrual.AccrualStatus.CAPITALIZED);
                        accrual.setCapitalized(true);
                        accrual.setCapitalizedAt(java.time.LocalDateTime.now());
                        accrual.setCapitalizationRef(capitalizationRef);
                    }

                    capitalizedCount++;
                    log.info("Capitalized interest for account {}: amount={}", account.getAccountNumber(), roundedInterest);

                } catch (Exception e) {
                    log.error("Failed to capitalize interest for account {}: {}",
                            accruals.get(0).getAccountNumber(), e.getMessage(), e);
                    errorCount++;
                }
            }

            log.info("Monthly interest capitalization completed: capitalized={}, errors={}",
                    capitalizedCount, errorCount);

        } catch (Exception e) {
            log.error("Monthly interest capitalization job failed: {}", e.getMessage(), e);
        }
    }

    @Transactional(readOnly = true)
    public List<InterestAccrual> getAccrualsForAccount(String accountNumber, LocalDate fromDate, LocalDate toDate) {
        return accrualRepository.findByAccountNumberAndDateRange(
                accountNumber, fromDate, toDate);
    }

    @Transactional(readOnly = true)
    public BigDecimal getTotalUncapitalizedInterest(String accountNumber) {
        return accrualRepository.getTotalUncapitalizedInterest(accountNumber);
    }

    private BigDecimal calculateDailyInterest(BigDecimal balance, BigDecimal annualRate, LocalDate date) {
        int dayCountBasis = isLeapYear(date) ? 366 : 365;

        // Daily interest = Balance × Annual Rate / Day Count Basis
        BigDecimal dailyRate = annualRate.divide(BigDecimal.valueOf(100 * dayCountBasis), 10, RoundingMode.HALF_UP);
        BigDecimal dailyInterest = balance.multiply(dailyRate);

        // Round to 4 decimal places for internal accrual precision
        return dailyInterest.setScale(4, RoundingMode.HALF_UP);
    }

    private boolean isLeapYear(LocalDate date) {
        int year = date.getYear();
        return (year % 4 == 0 && year % 100 != 0) || (year % 400 == 0);
    }

    private AccountTier getEffectiveTierForAccount(Account account) {
        // Get the account's tier from tier service
        // For simplicity, we'll use the first active tier for the account type
        // In production, this would check the account's assigned tier
        var tiers = tierRepository.findEffectiveTiersByType(account.getAccountType(), LocalDate.now());
        return tiers.isEmpty() ? null : tiers.get(0);
    }

    private void postInterestCapitalizationJournal(String accountNumber, BigDecimal amount, String capitalizationRef) {
        List<JournalLineRequest> lines = List.of(
                JournalLineRequest.builder()
                        .accountCode("4000") // Interest Income
                        .direction(com.citicore.ledger.dto.JournalLineRequest.JournalLineDirection.CREDIT)
                        .amount(amount)
                        .customerAccountNumber(accountNumber)
                        .description("Interest capitalization")
                        .build(),
                JournalLineRequest.builder()
                        .accountCode("2000-" + accountNumber) // Customer Deposits
                        .direction(com.citicore.ledger.dto.JournalLineRequest.JournalLineDirection.DEBIT)
                        .amount(amount)
                        .customerAccountNumber(accountNumber)
                        .description("Interest capitalization")
                        .build()
        );

        // Get account to fetch authUserId for audit trail
        Account account = accountRepository.findByAccountNumber(accountNumber)
                .orElseThrow(() -> new AccountNotFoundException("Account not found: " + accountNumber));

        accountService.postJournalEntry(
                "CAP_" + UUID.randomUUID().toString().substring(0, 8),
                capitalizationRef,
                "INTEREST_CAPITALIZATION",
                lines,
                "Interest capitalization for account " + accountNumber,
                capitalizationRef,
                account.getAuthUserId() != null ? account.getAuthUserId() : 0L
        );
    }
}