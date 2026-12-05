package com.citicore.ledger.repository;

import com.citicore.ledger.entity.JournalEntry;
import com.citicore.ledger.entity.JournalLine;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface JournalLineRepository extends JpaRepository<JournalLine, Long> {

    List<JournalLine> findByJournalEntry(JournalEntry journalEntry);

    List<JournalLine> findByAccountCode(String accountCode);

    @Query("SELECT jl FROM JournalLine jl WHERE jl.accountCode = :accountCode AND jl.journalEntry.status = 'POSTED'")
    List<JournalLine> findPostedLinesByAccountCode(@Param("accountCode") String accountCode);

    @Query("SELECT COALESCE(SUM(CASE WHEN jl.direction = 'DEBIT' THEN jl.amount ELSE 0 END), 0) " +
           "FROM JournalLine jl WHERE jl.accountCode = :accountCode AND jl.journalEntry.status = 'POSTED'")
    BigDecimal getTotalDebitsByAccount(@Param("accountCode") String accountCode);

    @Query("SELECT COALESCE(SUM(CASE WHEN jl.direction = 'CREDIT' THEN jl.amount ELSE 0 END), 0) " +
           "FROM JournalLine jl WHERE jl.accountCode = :accountCode AND jl.journalEntry.status = 'POSTED'")
    BigDecimal getTotalCreditsByAccount(@Param("accountCode") String accountCode);

    @Query("SELECT COALESCE(SUM(CASE WHEN jl.direction = 'DEBIT' THEN jl.amount ELSE -jl.amount END), 0) " +
           "FROM JournalLine jl WHERE jl.accountCode = :accountCode AND jl.journalEntry.status = 'POSTED'")
    BigDecimal getNetBalanceByAccount(@Param("accountCode") String accountCode);

    @Query("SELECT jl FROM JournalLine jl WHERE jl.customerAccountNumber = :accountNumber AND jl.journalEntry.status = 'POSTED' ORDER BY jl.journalEntry.accountingDate")
    List<JournalLine> findPostedLinesByCustomerAccount(@Param("accountNumber") String accountNumber);

    // Trial balance methods with date cutoff
    @Query("SELECT COALESCE(SUM(CASE WHEN jl.direction = 'DEBIT' THEN jl.amount ELSE 0 END), 0) " +
           "FROM JournalLine jl WHERE jl.accountCode = :accountCode " +
           "AND jl.journalEntry.status = 'POSTED' AND jl.journalEntry.accountingDate <= :asOfDate")
    BigDecimal getTotalDebitsByAccountUpToDate(@Param("accountCode") String accountCode, @Param("asOfDate") LocalDate asOfDate);

    @Query("SELECT COALESCE(SUM(CASE WHEN jl.direction = 'CREDIT' THEN jl.amount ELSE 0 END), 0) " +
           "FROM JournalLine jl WHERE jl.accountCode = :accountCode " +
           "AND jl.journalEntry.status = 'POSTED' AND jl.journalEntry.accountingDate <= :asOfDate")
    BigDecimal getTotalCreditsByAccountUpToDate(@Param("accountCode") String accountCode, @Param("asOfDate") LocalDate asOfDate);
}