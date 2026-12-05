package com.citicore.ledger.service;

import com.citicore.ledger.dto.TrialBalanceLineResponse;
import com.citicore.ledger.dto.TrialBalanceResponse;
import com.citicore.ledger.entity.LedgerAccount;
import com.citicore.ledger.repository.JournalLineRepository;
import com.citicore.ledger.repository.LedgerAccountRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class TrialBalanceService {

    private final LedgerAccountRepository ledgerAccountRepository;
    private final JournalLineRepository journalLineRepository;
    /**
     * Generate trial balance as of a specific date.
     * Only includes POSTED journal entries up to the cutoff date.
     */
    @Transactional(readOnly = true)
    public TrialBalanceResponse generateTrialBalance(LocalDate asOfDate) {
        log.info("Generating trial balance as of {}", asOfDate);

        // Get all active, posting-eligible accounts
        List<LedgerAccount> accounts = ledgerAccountRepository.findAllActiveOrdered();

        List<TrialBalanceLineResponse> lines = accounts.stream()
                .map(account -> buildTrialBalanceLine(account, asOfDate))
                .collect(Collectors.toList());

        // Calculate totals
        BigDecimal totalDebits = lines.stream()
                .map(TrialBalanceLineResponse::getTotalDebits)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal totalCredits = lines.stream()
                .map(TrialBalanceLineResponse::getTotalCredits)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal difference = totalDebits.subtract(totalCredits);
        boolean balanced = difference.compareTo(BigDecimal.ZERO) == 0;

        log.info("Trial balance generated: totalDebits={}, totalCredits={}, balanced={}",
                totalDebits, totalCredits, balanced);

        return TrialBalanceResponse.builder()
                .asOfDate(asOfDate)
                .currency("INR")
                .lines(lines)
                .totalDebits(totalDebits)
                .totalCredits(totalCredits)
                .difference(difference)
                .balanced(balanced)
                .generatedAt(LocalDateTime.now())
                .build();
    }

    private TrialBalanceLineResponse buildTrialBalanceLine(LedgerAccount account, LocalDate asOfDate) {
        // Get totals from posted entries up to asOfDate
        BigDecimal totalDebits = journalLineRepository.getTotalDebitsByAccountUpToDate(account.getCode(), asOfDate);
        BigDecimal totalCredits = journalLineRepository.getTotalCreditsByAccountUpToDate(account.getCode(), asOfDate);

        BigDecimal closingDebitBalance = BigDecimal.ZERO;
        BigDecimal closingCreditBalance = BigDecimal.ZERO;

        if (account.getNormalBalanceSide() == LedgerAccount.NormalBalanceSide.DEBIT) {
            BigDecimal net = totalDebits.subtract(totalCredits);
            if (net.compareTo(BigDecimal.ZERO) > 0) {
                closingDebitBalance = net;
            } else {
                closingCreditBalance = net.abs();
            }
        } else {
            BigDecimal net = totalCredits.subtract(totalDebits);
            if (net.compareTo(BigDecimal.ZERO) > 0) {
                closingCreditBalance = net;
            } else {
                closingDebitBalance = net.abs();
            }
        }

        return TrialBalanceLineResponse.builder()
                .accountCode(account.getCode())
                .accountName(account.getName())
                .category(account.getCategory())
                .normalBalanceSide(account.getNormalBalanceSide())
                .totalDebits(totalDebits)
                .totalCredits(totalCredits)
                .closingDebitBalance(closingDebitBalance)
                .closingCreditBalance(closingCreditBalance)
                .build();
    }
}