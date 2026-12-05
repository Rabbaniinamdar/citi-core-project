package com.citicore.ledger.service;

import com.citicore.ledger.dto.ReconciliationReportResponse;
import com.citicore.ledger.dto.ReconciliationDiscrepancyResponse;
import com.citicore.ledger.dto.ReconciliationStatus;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
@Slf4j
public class ReconciliationService {

    private final JdbcTemplate jdbcTemplate;

    /**
     * Daily reconciliation job - runs at 2 AM daily.
     * Compares account balances, statements, and ledger.
     *
     * Schedule can be overridden via configuration:
     * citicore.ledger.reconciliation.cron=0 0 2 * * ?
     */
    @Scheduled(cron = "${citicore.ledger.reconciliation.cron:0 0 2 * * ?}")
    @Transactional
    public void runDailyReconciliation() {
        String runId = "RECON-" + LocalDate.now() + "-" + UUID.randomUUID().toString().substring(0, 8);
        LocalDateTime startedAt = LocalDateTime.now();
        LocalDate accountingCutoff = LocalDate.now().minusDays(1); // Previous day cutoff

        log.info("Starting daily reconciliation: runId={}, cutoff={}", runId, accountingCutoff);

        try {
            ReconciliationReportResponse report = generateReconciliationReport(accountingCutoff);

            // Log summary
            log.info("Reconciliation completed: runId={}, checked={}, matched={}, mismatched={}, status={}",
                    runId, report.getAccountsChecked(), report.getAccountsMatched(),
                    report.getAccountsMismatched(), report.getStatus());

            if (report.getStatus() != ReconciliationStatus.SUCCESS) {
                // In production: send alert via notification service
                log.warn("RECONCILIATION MISMATCHES DETECTED: runId={}, discrepancies={}",
                        runId, report.getDiscrepancies().size());
            }

        } catch (Exception e) {
            log.error("Reconciliation job failed: runId={}, error={}", runId, e.getMessage(), e);
            // In production: send critical alert
        }
    }

    /**
     * Generate reconciliation report for a specific cutoff date.
     */
    @Transactional(readOnly = true)
    public ReconciliationReportResponse generateReconciliationReport(LocalDate asOfDate) {
        String runId = "RECON-" + asOfDate + "-" + UUID.randomUUID().toString().substring(0, 8);
        LocalDateTime startedAt = LocalDateTime.now();

        List<ReconciliationDiscrepancyResponse> discrepancies = new ArrayList<>();
        int accountsChecked = 0;
        int accountsMatched = 0;
        int accountsMismatched = 0;

        // Get all customer accounts from account-service database
        List<Map<String, Object>> customerAccounts = jdbcTemplate.queryForList(
            "SELECT account_number, auth_user_id, account_type, balance, status, currency " +
            "FROM citicore_account.accounts WHERE status IN ('ACTIVE', 'DORMANT', 'FROZEN')"
        );

        for (Map<String, Object> account : customerAccounts) {
            String accountNumber = (String) account.get("account_number");
            BigDecimal accountBalance = (BigDecimal) account.get("balance");
            String currency = (String) account.get("currency");

            accountsChecked++;

            // Get latest statement balance
            BigDecimal statementBalance = getLatestStatementBalance(accountNumber);

            // Get ledger balance for this customer's deposit liability (2000-{accountNumber})
            BigDecimal ledgerBalance = getLedgerBalanceForAccount(accountNumber, asOfDate);

            boolean accountMatchesStatement = accountBalance.compareTo(statementBalance) == 0;
            boolean accountMatchesLedger = accountBalance.compareTo(ledgerBalance) == 0;
            boolean statementMatchesLedger = statementBalance.compareTo(ledgerBalance) == 0;

            if (accountMatchesStatement && accountMatchesLedger) {
                accountsMatched++;
            } else {
                accountsMismatched++;

                if (!accountMatchesStatement) {
                    discrepancies.add(ReconciliationDiscrepancyResponse.builder()
                            .accountNumber(accountNumber)
                            .discrepancyType("ACCOUNT_VS_STATEMENT")
                            .expectedBalance(accountBalance)
                            .actualBalance(statementBalance)
                            .difference(accountBalance.subtract(statementBalance))
                            .description("Account balance differs from latest statement balance")
                            .relatedTxnRef(getLatestStatementTxnRef(accountNumber))
                            .build());
                }

                if (!accountMatchesLedger) {
                    discrepancies.add(ReconciliationDiscrepancyResponse.builder()
                            .accountNumber(accountNumber)
                            .discrepancyType("ACCOUNT_VS_LEDGER")
                            .expectedBalance(accountBalance)
                            .actualBalance(ledgerBalance)
                            .difference(accountBalance.subtract(ledgerBalance))
                            .description("Account balance differs from ledger-derived balance")
                            .relatedTxnRef(getLatestLedgerTxnRef(accountNumber, asOfDate))
                            .build());
                }

                if (!statementMatchesLedger && accountMatchesStatement && accountMatchesLedger) {
                    discrepancies.add(ReconciliationDiscrepancyResponse.builder()
                            .accountNumber(accountNumber)
                            .discrepancyType("STATEMENT_VS_LEDGER")
                            .expectedBalance(statementBalance)
                            .actualBalance(ledgerBalance)
                            .difference(statementBalance.subtract(ledgerBalance))
                            .description("Statement balance differs from ledger-derived balance")
                            .relatedTxnRef(null)
                            .build());
                }
            }
        }

        // Check for unbalanced journals
        List<Map<String, Object>> unbalancedJournals = jdbcTemplate.queryForList(
            "SELECT je.journal_ref, je.txn_ref, je.accounting_date, je.status, " +
            "       COALESCE(SUM(CASE WHEN jl.direction = 'DEBIT' THEN jl.amount ELSE 0 END), 0) as total_debits, " +
            "       COALESCE(SUM(CASE WHEN jl.direction = 'CREDIT' THEN jl.amount ELSE 0 END), 0) as total_credits " +
            "FROM journal_entries je " +
            "LEFT JOIN journal_lines jl ON je.id = jl.journal_entry_id " +
            "WHERE je.status = 'POSTED' AND je.accounting_date <= ? " +
            "GROUP BY je.id, je.journal_ref, je.txn_ref, je.accounting_date, je.status " +
            "HAVING total_debits <> total_credits", asOfDate
        );

        for (Map<String, Object> uj : unbalancedJournals) {
            discrepancies.add(ReconciliationDiscrepancyResponse.builder()
                    .accountNumber("JOURNAL:" + uj.get("journal_ref"))
                    .discrepancyType("UNBALANCED_JOURNAL")
                    .expectedBalance(((BigDecimal) uj.get("total_credits")))
                    .actualBalance(((BigDecimal) uj.get("total_debits")))
                    .difference(((BigDecimal) uj.get("total_debits")).subtract((BigDecimal) uj.get("total_credits")))
                    .description("Posted journal entry is unbalanced")
                    .relatedTxnRef((String) uj.get("txn_ref"))
                    .build());
            accountsMismatched++;
        }

        // Check clearing account for aged items
        List<Map<String, Object>> agedClearing = jdbcTemplate.queryForList(
            "SELECT je.txn_ref, je.accounting_date, je.status, " +
            "       COALESCE(SUM(CASE WHEN jl.account_code = '2900' AND jl.direction = 'CREDIT' THEN jl.amount ELSE 0 END), 0) as clearing_credit, " +
            "       COALESCE(SUM(CASE WHEN jl.account_code = '2900' AND jl.direction = 'DEBIT' THEN jl.amount ELSE 0 END), 0) as clearing_debit " +
            "FROM journal_entries je " +
            "LEFT JOIN journal_lines jl ON je.id = jl.journal_entry_id " +
            "WHERE je.status = 'POSTED' AND je.accounting_date <= ? " +
            "  AND (jl.account_code = '2900' OR jl.account_code LIKE '2000-%') " +
            "GROUP BY je.id, je.txn_ref, je.accounting_date, je.status " +
            "HAVING clearing_credit > 0 AND clearing_debit = 0", asOfDate
        );

        for (Map<String, Object> ac : agedClearing) {
            long ageDays = java.time.temporal.ChronoUnit.DAYS.between(
                    ((java.sql.Date) ac.get("accounting_date")).toLocalDate(), LocalDate.now());

            if (ageDays > 1) { // Aged > 1 day
                discrepancies.add(ReconciliationDiscrepancyResponse.builder()
                        .accountNumber("CLEARING:" + ac.get("txn_ref"))
                        .discrepancyType("AGED_CLEARING")
                        .expectedBalance(BigDecimal.ZERO)
                        .actualBalance((BigDecimal) ac.get("clearing_credit"))
                        .difference((BigDecimal) ac.get("clearing_credit"))
                        .description("Transfer debit stage aged " + ageDays + " days without credit completion")
                        .relatedTxnRef((String) ac.get("txn_ref"))
                        .build());
            }
        }

        ReconciliationStatus status;
        if (discrepancies.isEmpty()) {
            status = ReconciliationStatus.SUCCESS;
        } else if (accountsMismatched < accountsChecked) {
            status = ReconciliationStatus.PARTIAL_MISMATCH;
        } else {
            status = ReconciliationStatus.FAILED;
        }

        LocalDateTime completedAt = LocalDateTime.now();

        return ReconciliationReportResponse.builder()
                .runId(runId)
                .startedAt(startedAt)
                .completedAt(completedAt)
                .accountingCutoff(asOfDate)
                .accountsChecked(accountsChecked)
                .accountsMatched(accountsMatched)
                .accountsMismatched(accountsMismatched)
                .discrepancies(discrepancies)
                .status(status)
                .failureReason(discrepancies.isEmpty() ? null : "Reconciliation discrepancies detected")
                .build();
    }

    private BigDecimal getLatestStatementBalance(String accountNumber) {
        try {
            return jdbcTemplate.queryForObject(
                "SELECT balance_after_txn FROM citicore_account.account_statements " +
                "WHERE account_number = ? ORDER BY created_at DESC LIMIT 1",
                BigDecimal.class, accountNumber);
        } catch (Exception e) {
            return BigDecimal.ZERO;
        }
    }

    private String getLatestStatementTxnRef(String accountNumber) {
        try {
            return jdbcTemplate.queryForObject(
                "SELECT txn_ref FROM citicore_account.account_statements " +
                "WHERE account_number = ? ORDER BY created_at DESC LIMIT 1",
                String.class, accountNumber);
        } catch (Exception e) {
            return null;
        }
    }

    private BigDecimal getLedgerBalanceForAccount(String accountNumber, LocalDate asOfDate) {
        try {
            return jdbcTemplate.queryForObject(
                "SELECT COALESCE(SUM(CASE WHEN jl.direction = 'DEBIT' THEN jl.amount ELSE -jl.amount END), 0) " +
                "FROM journal_lines jl " +
                "INNER JOIN journal_entries je ON jl.journal_entry_id = je.id " +
                "WHERE je.status = 'POSTED' " +
                "  AND je.accounting_date <= ? " +
                "  AND jl.account_code = ?",
                BigDecimal.class, asOfDate, "2000-" + accountNumber);
        } catch (Exception e) {
            return BigDecimal.ZERO;
        }
    }

    private String getLatestLedgerTxnRef(String accountNumber, LocalDate asOfDate) {
        try {
            return jdbcTemplate.queryForObject(
                "SELECT je.txn_ref FROM journal_lines jl " +
                "INNER JOIN journal_entries je ON jl.journal_entry_id = je.id " +
                "WHERE je.status = 'POSTED' " +
                "  AND je.accounting_date <= ? " +
                "  AND jl.account_code = ? " +
                "ORDER BY je.accounting_date DESC LIMIT 1",
                String.class, asOfDate, "2000-" + accountNumber);
        } catch (Exception e) {
            return null;
        }
    }
}