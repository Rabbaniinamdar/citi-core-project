package com.citicore.ledger.repository;

import com.citicore.ledger.entity.JournalEntry;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface JournalEntryRepository extends JpaRepository<JournalEntry, Long> {

    Optional<JournalEntry> findByJournalRef(String journalRef);

    Optional<JournalEntry> findByPostingIdentity(String postingIdentity);

    List<JournalEntry> findByTxnRef(String txnRef);

    List<JournalEntry> findByStatus(JournalEntry.JournalStatus status);

    List<JournalEntry> findByCorrelationId(String correlationId);

    List<JournalEntry> findBySourceService(String sourceService);

    @Query("SELECT je FROM JournalEntry je WHERE je.accountingDate <= :asOfDate AND je.status = 'POSTED' ORDER BY je.accountingDate DESC")
    List<JournalEntry> findPostedEntriesUpToDate(@Param("asOfDate") LocalDate asOfDate);

    @Query("SELECT je FROM JournalEntry je WHERE je.accountingDate <= :asOfDate AND je.status = 'POSTED' ORDER BY je.accountingDate DESC")
    Page<JournalEntry> findPostedEntriesUpToDate(@Param("asOfDate") LocalDate asOfDate, Pageable pageable);

    @Query("SELECT je FROM JournalEntry je WHERE je.status = 'POSTED' AND je.accountingDate BETWEEN :fromDate AND :toDate ORDER BY je.accountingDate DESC")
    List<JournalEntry> findPostedEntriesByDateRange(@Param("fromDate") LocalDate fromDate, @Param("toDate") LocalDate toDate);

    boolean existsByPostingIdentity(String postingIdentity);

    boolean existsByJournalRef(String journalRef);

    @Query("SELECT COUNT(je) FROM JournalEntry je WHERE je.status = 'POSTED' AND je.accountingDate <= :asOfDate")
    long countPostedEntriesUpToDate(@Param("asOfDate") LocalDate asOfDate);
}