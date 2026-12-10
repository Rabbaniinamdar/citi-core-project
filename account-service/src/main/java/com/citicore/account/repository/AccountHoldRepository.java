package com.citicore.account.repository;

import com.citicore.account.entity.Account;
import com.citicore.account.entity.AccountHold;
import com.citicore.account.entity.AccountHold.HoldStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

@Repository
public interface AccountHoldRepository extends JpaRepository<AccountHold, Long> {

    Optional<AccountHold> findByIdempotencyRef(String idempotencyRef);

    boolean existsByIdempotencyRef(String idempotencyRef);

    List<AccountHold> findByAccountNumberAndStatus(String accountNumber, HoldStatus status);

    List<AccountHold> findByAccountNumberAndStatusIn(String accountNumber, List<HoldStatus> statuses);

    @Query("SELECT COALESCE(SUM(h.remainingAmount), 0) FROM AccountHold h WHERE h.accountNumber = :accountNumber AND h.status IN (:statuses)")
    BigDecimal getTotalActiveHolds(@Param("accountNumber") String accountNumber, @Param("statuses") List<AccountHold.HoldStatus> statuses);

    @Query("SELECT h FROM AccountHold h WHERE h.expiryTimestamp IS NOT NULL AND h.expiryTimestamp <= :now AND h.status = 'ACTIVE'")
    List<AccountHold> findExpiredHolds(@Param("now") java.time.LocalDateTime now);

    @Query("SELECT h FROM AccountHold h WHERE h.accountNumber = :accountNumber AND h.status = 'ACTIVE' AND h.expiryTimestamp IS NOT NULL AND h.expiryTimestamp <= :now")
    List<AccountHold> findExpiredHoldsForAccount(@Param("accountNumber") String accountNumber, @Param("now") java.time.LocalDateTime now);

    Optional<AccountHold> findByIdempotencyRefWithLock(String idempotencyRef);
}