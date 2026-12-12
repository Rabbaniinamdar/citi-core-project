package com.citicore.account.client;

import com.citicore.account.config.FeignClientConfig;
import com.citicore.ledger.dto.JournalEntryRequest;
import com.citicore.ledger.dto.JournalEntryResponse;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@FeignClient(name = "ledger-service", configuration = FeignClientConfig.class, fallbackFactory = LedgerClientFallback.class)
public interface LedgerClient {

    @PostMapping("/api/v1/ledger/journal-entries")
    JournalEntryResponse postJournalEntry(@RequestBody JournalEntryRequest request);

    @GetMapping("/api/v1/ledger/journal-entries/by-posting-identity/{postingIdentity}")
    JournalEntryResponse getByPostingIdentity(@PathVariable String postingIdentity);

    @GetMapping("/api/v1/ledger/journal-entries/by-txn-ref/{txnRef}")
    List<JournalEntryResponse> getByTxnRef(@PathVariable String txnRef);

    @PostMapping("/api/v1/ledger/journal-entries/{journalRef}/reverse")
    JournalEntryResponse reverseJournalEntry(@PathVariable String journalRef,
                                             @RequestParam String reversalPostingIdentity,
                                             @RequestParam(required = false) String description);
}