package com.citicore.account.client;

import com.citicore.ledger.dto.JournalEntryRequest;
import com.citicore.ledger.dto.JournalEntryResponse;
import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;

@Component
public class LedgerClientFallback implements FallbackFactory<LedgerClient> {

    @Override
    public LedgerClient create(Throwable cause) {
        return new LedgerClient() {
            @Override
            public JournalEntryResponse postJournalEntry(JournalEntryRequest request) {
                throw new IllegalStateException(
                        "Ledger service unavailable — cannot post journal entry for txnRef " +
                                request.getTxnRef() + ". Fail-closed: financial operation rejected. Cause: " + cause.getMessage(),
                        cause
                );
            }

            @Override
            public JournalEntryResponse getByPostingIdentity(String postingIdentity) {
                throw new IllegalStateException(
                        "Ledger service unavailable — cannot retrieve journal entry by posting identity. Cause: " + cause.getMessage(),
                        cause
                );
            }

            @Override
            public List<JournalEntryResponse> getByTxnRef(String txnRef) {
                return Collections.emptyList();
            }

            @Override
            public JournalEntryResponse reverseJournalEntry(String journalRef, String reversalPostingIdentity, String description) {
                throw new IllegalStateException(
                        "Ledger service unavailable — cannot reverse journal entry. Cause: " + cause.getMessage(),
                        cause
                );
            }
        };
    }
}