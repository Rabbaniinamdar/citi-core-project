package com.citicore.ledger.controller;

import com.citicore.ledger.dto.JournalEntryRequest;
import com.citicore.ledger.dto.JournalEntryResponse;
import com.citicore.ledger.service.JournalEntryService;
import com.citicore.ledger.service.TrialBalanceService;
import com.citicore.ledger.service.ReconciliationService;
import com.citicore.ledger.dto.TrialBalanceResponse;
import com.citicore.ledger.dto.ReconciliationReportResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1/ledger")
@RequiredArgsConstructor
@Slf4j
public class LedgerController {

    private final JournalEntryService journalEntryService;
    private final TrialBalanceService trialBalanceService;
    private final ReconciliationService reconciliationService;

    /**
     * Post a new journal entry.
     * Requires SERVICE_INTERNAL permission (service-to-service calls only).
     */
    @PostMapping("/journal-entries")
    @PreAuthorize("hasPermission('SERVICE_INTERNAL', 'WRITE')")
    public ResponseEntity<JournalEntryResponse> postJournalEntry(@Valid @RequestBody JournalEntryRequest request) {
        log.info("POST /journal-entries: txnRef={}, postingIdentity={}",
                request.getTxnRef(), request.getPostingIdentity());
        JournalEntryResponse response = journalEntryService.postJournalEntry(request);
        return ResponseEntity.ok(response);
    }

    /**
     * Get journal entry by posting identity (idempotency check).
     */
    @GetMapping("/journal-entries/by-posting-identity/{postingIdentity}")
    @PreAuthorize("hasPermission('SERVICE_INTERNAL', 'READ')")
    public ResponseEntity<JournalEntryResponse> getByPostingIdentity(@PathVariable String postingIdentity) {
        JournalEntryResponse response = journalEntryService.getByPostingIdentity(postingIdentity);
        return ResponseEntity.ok(response);
    }

    /**
     * Get journal entry by journal reference.
     */
    @GetMapping("/journal-entries/by-journal-ref/{journalRef}")
    @PreAuthorize("hasPermission('SERVICE_INTERNAL', 'READ')")
    public ResponseEntity<JournalEntryResponse> getByJournalRef(@PathVariable String journalRef) {
        JournalEntryResponse response = journalEntryService.getByJournalRef(journalRef);
        return ResponseEntity.ok(response);
    }

    /**
     * Get all journal entries for a transaction reference.
     */
    @GetMapping("/journal-entries/by-txn-ref/{txnRef}")
    @PreAuthorize("hasPermission('SERVICE_INTERNAL', 'READ')")
    public ResponseEntity<List<JournalEntryResponse>> getByTxnRef(@PathVariable String txnRef) {
        List<JournalEntryResponse> response = journalEntryService.getByTxnRef(txnRef);
        return ResponseEntity.ok(response);
    }

    /**
     * Reverse a posted journal entry.
     */
    @PostMapping("/journal-entries/{journalRef}/reverse")
    @PreAuthorize("hasPermission('SERVICE_INTERNAL', 'WRITE')")
    public ResponseEntity<JournalEntryResponse> reverseJournalEntry(
            @PathVariable String journalRef,
            @RequestParam String reversalPostingIdentity,
            @RequestParam(required = false) String description) {
        log.info("POST /journal-entries/{}/reverse: reversalPostingIdentity={}",
                journalRef, reversalPostingIdentity);
        JournalEntryResponse response = journalEntryService.reverseJournalEntry(
                journalRef, reversalPostingIdentity, description);
        return ResponseEntity.ok(response);
    }

    /**
     * Generate trial balance as of a specific date.
     * Requires ledger reporting permission.
     */
    @GetMapping("/trial-balance")
    @PreAuthorize("hasPermission('LEDGER_REPORT', 'READ')")
    public ResponseEntity<TrialBalanceResponse> getTrialBalance(
            @RequestParam(required = false) LocalDate asOfDate) {
        LocalDate date = asOfDate != null ? asOfDate : LocalDate.now();
        log.info("GET /trial-balance: asOfDate={}", date);
        TrialBalanceResponse response = trialBalanceService.generateTrialBalance(date);
        return ResponseEntity.ok(response);
    }

    /**
     * Get reconciliation report.
     * Requires ledger reporting permission.
     */
    @GetMapping("/reconciliation")
    @PreAuthorize("hasPermission('LEDGER_REPORT', 'READ')")
    public ResponseEntity<ReconciliationReportResponse> getReconciliationReport(
            @RequestParam(required = false) LocalDate asOfDate) {
        LocalDate date = asOfDate != null ? asOfDate : LocalDate.now();
        log.info("GET /reconciliation: asOfDate={}", date);
        ReconciliationReportResponse response = reconciliationService.generateReconciliationReport(date);
        return ResponseEntity.ok(response);
    }

    /**
     * Health check endpoint.
     */
    @GetMapping("/health")
    public ResponseEntity<String> health() {
        return ResponseEntity.ok("Ledger Service is running");
    }
}