        package com.citicore.gateway.repository;

        import com.citicore.gateway.entity.Beneficiary;
        import org.springframework.data.domain.Page;
        import org.springframework.data.domain.Pageable;
        import org.springframework.data.jpa.repository.JpaRepository;
        import org.springframework.data.jpa.repository.Query;
        import org.springframework.data.repository.query.Param;
        import org.springframework.stereotype.Repository;

        import java.time.LocalDateTime;
        import java.util.List;
        import java.util.Optional;

        @Repository
        public interface BeneficiaryRepository extends JpaRepository<Beneficiary, Long> {

        Optional<Beneficiary> findByIdAndAuthUserId(Long id, Long authUserId);

        List<Beneficiary> findByAuthUserIdAndActiveTrue(Long authUserId);

        Page<Beneficiary> findByAuthUserIdAndActiveTrue(Long authUserId, Pageable pageable);

        List<Beneficiary> findByAuthUserIdAndAccountNumberAndIfscCode(
                Long authUserId, String accountNumber, String ifscCode);

        boolean existsByAuthUserIdAndAccountNumberAndIfscCode(
                Long authUserId, String accountNumber, String ifscCode);

        @Query("SELECT b FROM Beneficiary b WHERE b.authUserId = :authUserId AND b.active = TRUE AND b.verificationStatus = 'VERIFIED'")
        List<Beneficiary> findVerifiedBeneficiariesByAuthUserId(@Param("authUserId") Long authUserId);

        boolean existsByAuthUserIdAndAccountNumberAndIfscCodeAndActiveTrueAndVerificationStatus(
                Long authUserId, String accountNumber, String ifscCode, Beneficiary.VerificationStatus verificationStatus);

        long countByAuthUserIdAndCreatedAtBetween(Long authUserId, LocalDateTime start, LocalDateTime end);

        @Query("SELECT COUNT(b) FROM Beneficiary b WHERE b.authUserId = :authUserId AND b.verificationStatus != 'PENDING_VERIFICATION' AND b.verificationTimestamp BETWEEN :start AND :end")
        long countVerificationsByAuthUserIdAndDate(@Param("authUserId") Long authUserId, @Param("start") LocalDateTime start, @Param("end") LocalDateTime end);
        }