package com.citicore.account.repository;

import com.citicore.account.entity.AccountStatement;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public interface AccountStatementRepository extends JpaRepository<AccountStatement, Long> {

    /**
     * Idempotency check — used in debit() and credit() before processing.
     * If a statement with this txnRef already exists, the operation was already
     * processed. Safe to skip — prevents double debit/credit on Kafka redelivery.
     */
    boolean existsByTxnRef(String txnRef);

    /** Last 10 transactions for mini-statement endpoint. */
    List<AccountStatement> findTop10ByAccountNumberOrderByCreatedAtDesc(String accountNumber);

    /** Full paginated statement. */
    Page<AccountStatement> findByAccountNumberOrderByCreatedAtDesc(
            String accountNumber, Pageable pageable);

    @Query("SELECT s FROM AccountStatement s WHERE s.accountNumber = :accountNumber AND s.createdAt >= :since ORDER BY s.createdAt DESC")
    List<AccountStatement> findByAccountNumberAndCreatedAtAfterOrderByCreatedAtDesc(
            @Param("accountNumber") String accountNumber, @Param("since") LocalDateTime since);

    @Query("SELECT s FROM AccountStatement s WHERE s.accountNumber = :accountNumber AND s.createdAt >= :startDate AND s.createdAt <= :endDate ORDER BY s.createdAt")
    List<AccountStatement> findByAccountNumberAndDateRange(
            @Param("accountNumber") String accountNumber,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);

    @Query("SELECT s FROM AccountStatement s WHERE s.accountNumber = :accountNumber AND s.createdAt >= :startDate AND s.createdAt <= :endDate ORDER BY s.createdAt")
    Page<AccountStatement> findByAccountNumberAndDateRange(
            @Param("accountNumber") String accountNumber,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate,
            Pageable pageable);

    @Query("""
            SELECT s
            FROM AccountStatement s
            WHERE s.accountNumber = :accountNumber
              AND (
                    :startDate IS NULL
                    OR s.transactionDate >= :startDate
                  )
              AND (
                    :endDateExclusive IS NULL
                    OR s.transactionDate < :endDateExclusive
                  )
            """)
    Page<AccountStatement> findStatement(
            @Param("accountNumber") String accountNumber,
            @Param("startDate") LocalDateTime startDate,
            @Param("endDateExclusive") LocalDateTime endDateExclusive,
            Pageable pageable
    );   
}