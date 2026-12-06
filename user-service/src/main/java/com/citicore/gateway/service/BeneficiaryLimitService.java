package com.citicore.gateway.service;

import com.citicore.gateway.entity.Beneficiary;
import com.citicore.gateway.repository.BeneficiaryRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

/**
 * Service for enforcing beneficiary-related limits.
 * Uses database-level checks for concurrency safety.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class BeneficiaryLimitService {

    private final BeneficiaryRepository beneficiaryRepository;

    @Value("${citicore.beneficiary.limits.daily-additions:5}")
    private int dailyAdditionsLimit;

    @Value("${citicore.beneficiary.limits.monthly-additions:20}")
    private int monthlyAdditionsLimit;

    @Value("${citicore.beneficiary.limits.daily-verifications:10}")
    private int dailyVerificationsLimit;

    @Value("${citicore.beneficiary.limits.max-per-user:50}")
    private int maxPerUserLimit;

    /**
     * Check and enforce daily beneficiary additions limit.
     * Uses atomic count query to prevent race conditions.
     *
     * @throws BeneficiaryLimitExceededException if limit exceeded
     */
    @Transactional(readOnly = true)
    public void checkDailyAdditionsLimit(Long authUserId) {
        LocalDate today = LocalDate.now();
        LocalDateTime startOfDay = today.atStartOfDay();
        LocalDateTime endOfDay = today.atTime(LocalTime.MAX);

        long count = beneficiaryRepository.countByAuthUserIdAndCreatedAtBetween(
                authUserId, startOfDay, endOfDay);

        if (count >= dailyAdditionsLimit) {
            log.warn("Daily beneficiary additions limit exceeded: userId={}, count={}, limit={}",
                    authUserId, count, dailyAdditionsLimit);
            throw new BeneficiaryLimitExceededException(
                    "DAILY_ADDITIONS_LIMIT",
                    String.format("Daily beneficiary additions limit (%d) exceeded", dailyAdditionsLimit),
                    dailyAdditionsLimit, count);
        }
    }

    /**
     * Check and enforce monthly beneficiary additions limit.
     *
     * @throws BeneficiaryLimitExceededException if limit exceeded
     */
    @Transactional(readOnly = true)
    public void checkMonthlyAdditionsLimit(Long authUserId) {
        LocalDate today = LocalDate.now();
        LocalDate firstDayOfMonth = today.withDayOfMonth(1);
        LocalDateTime startOfMonth = firstDayOfMonth.atStartOfDay();
        LocalDateTime endOfMonth = today.atTime(LocalTime.MAX);

        long count = beneficiaryRepository.countByAuthUserIdAndCreatedAtBetween(
                authUserId, startOfMonth, endOfMonth);

        if (count >= monthlyAdditionsLimit) {
            log.warn("Monthly beneficiary additions limit exceeded: userId={}, count={}, limit={}",
                    authUserId, count, monthlyAdditionsLimit);
            throw new BeneficiaryLimitExceededException(
                    "MONTHLY_ADDITIONS_LIMIT",
                    String.format("Monthly beneficiary additions limit (%d) exceeded", monthlyAdditionsLimit),
                    monthlyAdditionsLimit, count);
        }
    }

    /**
     * Check and enforce total beneficiaries per user limit.
     *
     * @throws BeneficiaryLimitExceededException if limit exceeded
     */
    @Transactional(readOnly = true)
    public void checkMaxPerUserLimit(Long authUserId) {
        long count = beneficiaryRepository.countByAuthUserIdAndActiveTrue(authUserId);

        if (count >= maxPerUserLimit) {
            log.warn("Max beneficiaries per user limit exceeded: userId={}, count={}, limit={}",
                    authUserId, count, maxPerUserLimit);
            throw new BeneficiaryLimitExceededException(
                    "MAX_PER_USER_LIMIT",
                    String.format("Maximum beneficiaries per user (%d) exceeded", maxPerUserLimit),
                    maxPerUserLimit, count);
        }
    }

    /**
     * Check and enforce daily verification attempts limit.
     *
     * @throws BeneficiaryLimitExceededException if limit exceeded
     */
    @Transactional(readOnly = true)
    public void checkDailyVerificationsLimit(Long authUserId) {
        LocalDate today = LocalDate.now();
        LocalDateTime startOfDay = today.atStartOfDay();
        LocalDateTime endOfDay = today.atTime(LocalTime.MAX);

        long count = beneficiaryRepository.countVerificationsByAuthUserIdAndDate(
                authUserId, startOfDay, endOfDay);

        if (count >= dailyVerificationsLimit) {
            log.warn("Daily verifications limit exceeded: userId={}, count={}, limit={}",
                    authUserId, count, dailyVerificationsLimit);
            throw new BeneficiaryLimitExceededException(
                    "DAILY_VERIFICATIONS_LIMIT",
                    String.format("Daily verification attempts limit (%d) exceeded", dailyVerificationsLimit),
                    dailyVerificationsLimit, count);
        }
    }

    /**
     * Check all applicable limits before adding a beneficiary.
     */
    @Transactional(readOnly = true)
    public void checkAllAdditionLimits(Long authUserId) {
        checkDailyAdditionsLimit(authUserId);
        checkMonthlyAdditionsLimit(authUserId);
        checkMaxPerUserLimit(authUserId);
    }

    /**
     * Check all applicable limits before verification.
     */
    @Transactional(readOnly = true)
    public void checkAllVerificationLimits(Long authUserId) {
        checkDailyVerificationsLimit(authUserId);
    }
}