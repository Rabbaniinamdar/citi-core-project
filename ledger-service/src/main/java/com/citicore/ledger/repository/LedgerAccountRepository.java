package com.citicore.ledger.repository;

import com.citicore.ledger.entity.LedgerAccount;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface LedgerAccountRepository extends JpaRepository<LedgerAccount, Long> {

    Optional<LedgerAccount> findByCode(String code);

    List<LedgerAccount> findByCategory(LedgerAccount.AccountCategory category);

    List<LedgerAccount> findByParentCode(String parentCode);

    List<LedgerAccount> findByIsActiveTrueAndIsPostingEligibleTrue();

    List<LedgerAccount> findByCodeStartingWith(String prefix);

    @Query("SELECT la FROM LedgerAccount la WHERE la.code = :code AND la.isActive = TRUE AND la.isPostingEligible = TRUE")
    Optional<LedgerAccount> findPostingEligibleByCode(@Param("code") String code);

    boolean existsByCode(String code);

    @Query("SELECT la FROM LedgerAccount la WHERE la.isActive = TRUE ORDER BY la.category, la.code")
    List<LedgerAccount> findAllActiveOrdered();
}