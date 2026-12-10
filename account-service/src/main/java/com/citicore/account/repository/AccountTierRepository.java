package com.citicore.account.repository;

import com.citicore.account.entity.AccountTier;
import com.citicore.account.entity.AccountType;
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
public interface AccountTierRepository extends JpaRepository<AccountTier, Long> {

    Optional<AccountTier> findByCode(String code);

    boolean existsByCode(String code);

    List<AccountTier> findByAccountType(AccountType accountType);

    List<AccountTier> findByAccountTypeAndIsActiveTrue(AccountType accountType);

    List<AccountTier> findByIsActiveTrue();

    @Query("SELECT t FROM AccountTier t WHERE t.accountType = :accountType AND t.isActive = TRUE AND t.effectiveFrom <= :date AND (t.effectiveTo IS NULL OR t.effectiveTo >= :date)")
    List<AccountTier> findEffectiveTiersByType(@Param("accountType") AccountType accountType, @Param("date") java.time.LocalDate date);

    @Query("SELECT t FROM AccountTier t WHERE t.code = :code AND t.isActive = TRUE AND t.effectiveFrom <= :date AND (t.effectiveTo IS NULL OR t.effectiveTo >= :date)")
    Optional<AccountTier> findEffectiveTierByCode(@Param("code") String code, @Param("date") java.time.LocalDate date);

    Page<AccountTier> findByIsActiveTrue(Pageable pageable);
}