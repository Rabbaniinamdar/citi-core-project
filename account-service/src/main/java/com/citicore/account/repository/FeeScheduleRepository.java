package com.citicore.account.repository;

import com.citicore.account.entity.FeeSchedule;
import com.citicore.account.entity.AccountTier;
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
public interface FeeScheduleRepository extends JpaRepository<FeeSchedule, Long> {

    Optional<FeeSchedule> findByCode(String code);

    boolean existsByCode(String code);

    List<FeeSchedule> findByAccountTier(AccountTier accountTier);

    List<FeeSchedule> findByAccountTierAndIsActiveTrue(AccountTier accountTier);

    @Query("SELECT f FROM FeeSchedule f WHERE f.accountTier = :tier AND f.isActive = TRUE AND f.effectiveFrom <= :date AND (f.effectiveTo IS NULL OR f.effectiveTo >= :date)")
    List<FeeSchedule> findEffectiveFeesByTier(@Param("tier") AccountTier tier, @Param("date") java.time.LocalDate date);

    @Query("SELECT f FROM FeeSchedule f WHERE f.accountTier = :tier AND f.feeType = :type AND f.isActive = TRUE AND f.effectiveFrom <= :date AND (f.effectiveTo IS NULL OR f.effectiveTo >= :date)")
    Optional<FeeSchedule> findEffectiveFeeByTierAndType(@Param("tier") AccountTier tier, @Param("type") FeeSchedule.FeeType type, @Param("date") java.time.LocalDate date);

    Page<FeeSchedule> findByAccountTier(AccountTier accountTier, org.springframework.data.domain.Pageable pageable);
}