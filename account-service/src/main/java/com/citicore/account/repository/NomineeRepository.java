package com.citicore.account.repository;

import com.citicore.account.entity.Nominee;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface NomineeRepository extends JpaRepository<Nominee, Long> {

    Optional<Nominee> findByAccountNumberAndIsActiveTrue(String accountNumber);

    List<Nominee> findByAccountNumber(String accountNumber);

    List<Nominee> findByAuthUserId(Long authUserId);

    @Query("SELECT n FROM Nominee n WHERE n.accountNumber = :accountNumber AND n.isActive = TRUE")
    Optional<Nominee> findActiveNomineeByAccountNumber(@Param("accountNumber") String accountNumber);
}