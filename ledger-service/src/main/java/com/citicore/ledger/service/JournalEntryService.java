package com.citicore.ledger.service;

import com.citicore.ledger.dto.JournalEntryRequest;
import com.citicore.ledger.dto.JournalEntryResponse;
import com.citicore.ledger.dto.JournalLineRequest;
import com.citicore.ledger.dto.JournalLineResponse;
import com.citicore.ledger.entity.JournalEntry;
import com.citicore.ledger.entity.JournalLine;
import com.citicore.ledger.entity.LedgerAccount;
import com.citicore.ledger.exception.*;
import com.citicore.ledger.repository.JournalEntryRepository;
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
public class JournalEntryService {

    private final JournalEntryRepository journalEntryRepository;
    private final JournalLineRepository journalLineRepository;
    private final LedgerAccountRepository ledgerAccountRepository;

    /**
     * Post a new journal entry with full validation.
     *
     * Validation performed:
     * - At least 2 journal lines (double-entry)
     * - All accounts exist, are active, and posting eligible
     * - All amounts positive
     * - Consistent currency across entry
     * - Total debits = total credits
     * - Posting identity unique (idempotency)
     *
     * @param request Journal entry request
     * @return Posted journal entry response
     */
    @Transactional
    public JournalEntryResponse postJournalEntry(JournalEntryRequest request) {
        log.info("Posting journal entry: txnRef={}, postingIdentity={}, eventType={}",
                request.getTxnRef(), request.getPostingIdentity(), request.getEventType());

        // Validate posting identity uniqueness (idempotency)
        if (journalEntryRepository.existsByPostingIdentity(request.getPostingIdentity())) {
            log.warn("Duplicate posting identity: {}", request.getPostingIdentity());
            throw new DuplicatePostingException(
                    "Journal entry with posting identity '" + request.getPostingIdentity() + "' already exists");
        }

        // Validate journal ref uniqueness
        if (journalEntryRepository.existsByJournalRef(request.getTxnRef() + "-JE")) {
            log.warn("Duplicate journal reference for txnRef: {}", request.getTxnRef());
            throw new DuplicatePostingException(
                    "Journal entry for transaction '" + request.getTxnRef() + "' already exists");
        }

        // Validate minimum lines (double-entry)
        if (request.getLines() == null || request.getLines().size() < 2) {
            throw new UnbalancedJournalException("Journal entry must have at least 2 lines for double-entry");
        }

        // Validate all accounts and collect them
        List<LedgerAccount> accounts = validateAndGetAccounts(request.getLines());

        // Validate currency consistency
        validateCurrencyConsistency(request.getLines(), request.getCurrency(), accounts);

        // Validate amounts and directions
        validateLines(request.getLines());

        // Calculate totals and validate balance
        BigDecimal totalDebits = calculateTotalDebits(request.getLines());
        BigDecimal totalCredits = calculateTotalCredits(request.getLines());

        if (totalDebits.compareTo(totalCredits) != 0) {
            throw new UnbalancedJournalException(
                    String.format("Journal entry unbalanced: debits=%s, credits=%s", totalDebits, totalCredits));
        }

        // Create journal entry
        JournalEntry journalEntry = createJournalEntry(request, totalDebits, totalCredits);

        // Save journal entry (DRAFT status)
        journalEntry = journalEntryRepository.save(journalEntry);

        // Save journal lines
        saveJournalLines(journalEntry, request.getLines(), accounts);

        // Post the journal entry (transition to POSTED status)
        // This will trigger the database trigger for balance validation
        journalEntry.setStatus(JournalEntry.JournalStatus.POSTED);
        journalEntry.setPostedAt(LocalDateTime.now());
        journalEntry.setPostedBy("SYSTEM");
        journalEntry = journalEntryRepository.save(journalEntry);

        log.info("Journal entry posted successfully: journalRef={}, id={}",
                journalEntry.getJournalRef(), journalEntry.getId());

        return mapToResponse(journalEntry);
    }

    /**
     * Get journal entry by posting identity (for idempotency checks).
     */
    @Transactional(readOnly = true)
    public JournalEntryResponse getByPostingIdentity(String postingIdentity) {
        JournalEntry journalEntry = journalEntryRepository.findByPostingIdentity(postingIdentity)
                .orElseThrow(() -> new LedgerException("Journal entry not found: " + postingIdentity));
        return mapToResponse(journalEntry);
    }

    /**
     * Get journal entry by journal reference.
     */
    @Transactional(readOnly = true)
    public JournalEntryResponse getByJournalRef(String journalRef) {
        JournalEntry journalEntry = journalEntryRepository.findByJournalRef(journalRef)
                .orElseThrow(() -> new LedgerException("Journal entry not found: " + journalRef));
        return mapToResponse(journalEntry);
    }

    /**
     * Get all journal entries for a transaction reference.
     */
    @Transactional(readOnly = true)
    public List<JournalEntryResponse> getByTxnRef(String txnRef) {
        return journalEntryRepository.findByTxnRef(txnRef).stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    /**
     * Reverse a posted journal entry by creating a compensating entry.
     *
     * @param originalJournalRef The journal reference to reverse
     * @param reversalPostingIdentity Unique identity for the reversal
     * @param description Description for the reversal
     * @return The reversal journal entry
     */
    @Transactional
    public JournalEntryResponse reverseJournalEntry(String originalJournalRef,
                                                     String reversalPostingIdentity,
                                                     String description) {
        JournalEntry original = journalEntryRepository.findByJournalRef(originalJournalRef)
                .orElseThrow(() -> new LedgerException("Original journal entry not found: " + originalJournalRef));

        if (original.getStatus() != JournalEntry.JournalStatus.POSTED) {
            throw new LedgerException("Can only reverse POSTED journal entries");
        }

        // Check if already reversed
        if (journalEntryRepository.existsByPostingIdentity(reversalPostingIdentity)) {
            throw new DuplicatePostingException("Reversal already exists: " + reversalPostingIdentity);
        }

        // Create reversal lines (swap debit/credit)
        List<JournalLineRequest> reversalLines = original.getLines().stream()
                .map(line -> JournalLineRequest.builder()
                        .accountCode(line.getAccountCode())
                        .direction(line.getDirection() == JournalLine.Direction.DEBIT
                                ? JournalLineRequest.JournalLineDirection.CREDIT
                                : JournalLineRequest.JournalLineDirection.DEBIT)
                        .amount(line.getAmount())
                        .customerAccountNumber(line.getCustomerAccountNumber())
                        .description("Reversal of " + originalJournalRef + ": " + (line.getDescription() != null ? line.getDescription() : ""))
                        .build())
                .collect(Collectors.toList());

        JournalEntryRequest reversalRequest = JournalEntryRequest.builder()
                .txnRef(original.getTxnRef() + "_REVERSAL")
                .postingIdentity(reversalPostingIdentity)
                .eventType("REVERSAL")
                .accountingDate(LocalDate.now())
                .currency(original.getCurrency())
                .description(description != null ? description : "Reversal of " + originalJournalRef)
                .originalJournalRef(originalJournalRef)
                .correlationId(original.getCorrelationId())
                .sourceService(original.getSourceService())
                .lines(reversalLines)
                .build();

        JournalEntryResponse reversal = postJournalEntry(reversalRequest);

        // Mark original as REVERSED
        original.setStatus(JournalEntry.JournalStatus.REVERSED);
        journalEntryRepository.save(original);

        return reversal;
    }

    // ─── Private Helper Methods ───

    private List<LedgerAccount> validateAndGetAccounts(List<JournalLineRequest> lines) {
        return lines.stream()
                .map(line -> ledgerAccountRepository.findPostingEligibleByCode(line.getAccountCode())
                        .orElseThrow(() -> new InvalidLedgerAccountException(
                                "Ledger account not found, inactive, or not posting eligible: " + line.getAccountCode())))
                .collect(Collectors.toList());
    }

    private void validateCurrencyConsistency(List<JournalLineRequest> lines, String entryCurrency,
                                              List<LedgerAccount> accounts) {
        // All accounts must match entry currency
        for (LedgerAccount account : accounts) {
            if (!account.getCurrency().equals(entryCurrency)) {
                throw new LedgerException(
                        String.format("Account %s currency (%s) does not match entry currency (%s)",
                                account.getCode(), account.getCurrency(), entryCurrency));
            }
        }
    }

    private void validateLines(List<JournalLineRequest> lines) {
        for (JournalLineRequest line : lines) {
            if (line.getAmount() == null || line.getAmount().compareTo(BigDecimal.ZERO) <= 0) {
                throw new LedgerException("Journal line amount must be positive: " + line.getAccountCode());
            }
            if (line.getDirection() == null) {
                throw new LedgerException("Journal line direction is required: " + line.getAccountCode());
            }
        }
    }

    private BigDecimal calculateTotalDebits(List<JournalLineRequest> lines) {
        return lines.stream()
                .filter(l -> l.getDirection() == JournalLineRequest.JournalLineDirection.DEBIT)
                .map(JournalLineRequest::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private BigDecimal calculateTotalCredits(List<JournalLineRequest> lines) {
        return lines.stream()
                .filter(l -> l.getDirection() == JournalLineRequest.JournalLineDirection.CREDIT)
                .map(JournalLineRequest::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private JournalEntry createJournalEntry(JournalEntryRequest request, BigDecimal totalDebits, BigDecimal totalCredits) {
        String journalRef = request.getTxnRef() + "-JE-" + System.currentTimeMillis();

        return JournalEntry.builder()
                .journalRef(journalRef)
                .txnRef(request.getTxnRef())
                .postingIdentity(request.getPostingIdentity())
                .eventType(request.getEventType())
                .status(JournalEntry.JournalStatus.DRAFT)
                .accountingDate(request.getAccountingDate())
                .currency(request.getCurrency())
                .description(request.getDescription())
                .originalJournalRef(request.getOriginalJournalRef())
                .correlationId(request.getCorrelationId())
                .sourceService(request.getSourceService())
                .build();
    }

    private void saveJournalLines(JournalEntry journalEntry, List<JournalLineRequest> lineRequests,
                                   List<LedgerAccount> accounts) {
        for (int i = 0; i < lineRequests.size(); i++) {
            JournalLineRequest req = lineRequests.get(i);
            LedgerAccount account = accounts.get(i);

            JournalLine line = JournalLine.builder()
                    .journalEntry(journalEntry)
                    .accountCode(req.getAccountCode())
                    .direction(JournalLine.Direction.valueOf(req.getDirection().name()))
                    .amount(req.getAmount())
                    .lineSequence(i + 1)
                    .customerAccountNumber(req.getCustomerAccountNumber())
                    .description(req.getDescription())
                    .build();

            journalLineRepository.save(line);
        }
    }

    private JournalEntryResponse mapToResponse(JournalEntry journalEntry) {
        List<JournalLineResponse> lineResponses = journalEntry.getLines().stream()
                .map(line -> {
                    LedgerAccount account = ledgerAccountRepository.findByCode(line.getAccountCode()).orElse(null);
                    return JournalLineResponse.builder()
                            .id(line.getId())
                            .accountCode(line.getAccountCode())
                            .accountName(account != null ? account.getName() : null)
                            .direction(line.getDirection())
                            .amount(line.getAmount())
                            .lineSequence(line.getLineSequence())
                            .customerAccountNumber(line.getCustomerAccountNumber())
                            .description(line.getDescription())
                            .createdAt(line.getCreatedAt())
                            .build();
                })
                .collect(Collectors.toList());

        BigDecimal totalDebits = journalEntry.getTotalDebits();
        BigDecimal totalCredits = journalEntry.getTotalCredits();

        return JournalEntryResponse.builder()
                .id(journalEntry.getId())
                .journalRef(journalEntry.getJournalRef())
                .txnRef(journalEntry.getTxnRef())
                .postingIdentity(journalEntry.getPostingIdentity())
                .eventType(journalEntry.getEventType())
                .status(journalEntry.getStatus())
                .accountingDate(journalEntry.getAccountingDate())
                .currency(journalEntry.getCurrency())
                .description(journalEntry.getDescription())
                .originalJournalRef(journalEntry.getOriginalJournalRef())
                .correlationId(journalEntry.getCorrelationId())
                .sourceService(journalEntry.getSourceService())
                .createdAt(journalEntry.getCreatedAt())
                .postedAt(journalEntry.getPostedAt())
                .postedBy(journalEntry.getPostedBy())
                .lines(lineResponses)
                .totalDebits(totalDebits)
                .totalCredits(totalCredits)
                .balanced(totalDebits.compareTo(totalCredits) == 0)
                .build();
    }
}