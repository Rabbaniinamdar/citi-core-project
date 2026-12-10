package com.citicore.account.repository;

import com.citicore.account.entity.InterestAccrual;
import com.citicore.account.entity.InterestAccrual.AccrualStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface InterestAccrualRepository extends JpaRepository<InterestAccrual, Long> {

    Optional<InterestAccrual> findByAccountNumberAndAccrualDate(String accountNumber, java.time.LocalDate accrualDate);

    List<InterestAccrual> findByAccountNumberAndStatus(String accountNumber, AccrualStatus status);

    @Query("SELECT i FROM InterestAccrual i WHERE i.accrualDate = :date AND i.status = 'ACCRUED'")
    List<InterestAccrual> findAccruedByDate(@Param("date") java.time.LocalDate date);

    @Query("SELECT i FROM InterestAccrual i WHERE i.accountNumber = :accountNumber AND i.accrualDate = :date")
    Optional<InterestAccrual> findByAccountAndDate(@Param("accountNumber") String accountNumber, @Param("date") java.time.LocalDate date);

    @Query("SELECT i FROM InterestAccrual i WHERE i.capitalized = FALSE AND i.status = 'ACCRUED' AND i.accrualDate < :date")
    List<InterestAccrual> findPendingCapitalization(@Param("date") java.time.LocalDate date);

    @Query("SELECT i FROM InterestAccrual i WHERE i.accountNumber = :accountNumber AND i.accrualDate >= :fromDate AND i.accrualDate <= :toDate ORDER BY i.accrualDate")
    List<InterestAccrual> findByAccountNumberAndDateRange(@Param("accountNumber") String accountNumber, @Param("fromDate") java.time.LocalDate fromDate, @Param("toDate") java.time.LocalDate toDate);

    boolean existsByAccountNumberAndAccrualDate(String accountNumber, java.time.LocalDate accrualDate);

    @Query("SELECT COALESCE(SUM(i.accruedInterest), 0) FROM InterestAccrual i WHERE i.accountNumber = :accountNumber AND i.status = 'ACCRUED'")
    java.math.BigDecimal getTotalUncapitalizedInterest(@Param("accountNumber") String accountNumber);
}