package com.citicore.account.service;

import com.citicore.account.dto.AccountTierRequest;
import com.citicore.account.dto.AccountTierResponse;
import com.citicore.account.dto.FeeScheduleRequest;
import com.citicore.account.dto.FeeScheduleResponse;
import com.citicore.account.entity.AccountTier;
import com.citicore.account.entity.AccountType;
import com.citicore.account.entity.FeeSchedule;
import com.citicore.account.exception.AccountTierNotFoundException;
import com.citicore.account.exception.InvalidTierConfigurationException;
import com.citicore.account.repository.AccountTierRepository;
import com.citicore.account.repository.FeeScheduleRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
@Slf4j
public class AccountTierService {

    private final AccountTierRepository tierRepository;
    private final FeeScheduleRepository feeScheduleRepository;

    // ─── Account Tier CRUD ───

    @Transactional
    public AccountTierResponse createTier(AccountTierRequest request) {
        log.info("Creating account tier: code={}, type={}", request.getCode(), request.getAccountType());

        validateTier(request);

        // Check for duplicate code
        if (tierRepository.existsByCode(request.getCode())) {
            throw new InvalidTierConfigurationException(
                    "Account tier with code '" + request.getCode() + "' already exists");
        }

        // Check for overlapping effective dates for same account type
        if (hasOverlappingTier(request.getAccountType(), request.getEffectiveFrom(), request.getEffectiveTo(), null)) {
            throw new InvalidTierConfigurationException(
                    "Tier effective dates overlap with existing tier for account type: " + request.getAccountType());
        }

        AccountTier tier = request.toEntity();
        tier = tierRepository.save(tier);
        log.info("Created account tier: id={}, code={}", tier.getId(), tier.getCode());
        return AccountTierResponse.from(tier);
    }

    @Transactional
    public AccountTierResponse updateTier(Long tierId, AccountTierRequest request) {
        log.info("Updating account tier: id={}", tierId);

        AccountTier tier = tierRepository.findById(tierId)
                .orElseThrow(() -> new AccountTierNotFoundException("Account tier not found: " + tierId));

        // Validate
        validateTier(request);

        // Check for overlapping effective dates (excluding self)
        if (hasOverlappingTier(request.getAccountType(), request.getEffectiveFrom(), request.getEffectiveTo(), tierId)) {
            throw new InvalidTierConfigurationException(
                    "Updated tier effective dates overlap with existing tier");
        }

        // Update fields
        tier.setName(request.getName());
        tier.setDescription(request.getDescription());
        tier.setAccountType(request.getAccountType());
        tier.setMinBalance(request.getMinBalance());
        tier.setMinOpeningDeposit(request.getMinOpeningDeposit());
        tier.setAnnualInterestRate(request.getAnnualInterestRate());
        tier.setEffectiveFrom(request.getEffectiveFrom());
        tier.setEffectiveTo(request.getEffectiveTo());
        tier.setIsActive(request.getIsActive());

        tier = tierRepository.save(tier);
        log.info("Updated account tier: id={}", tierId);
        return AccountTierResponse.from(tier);
    }

    @Transactional(readOnly = true)
    public AccountTierResponse getTierById(Long tierId) {
        AccountTier tier = tierRepository.findById(tierId)
                .orElseThrow(() -> new AccountTierNotFoundException("Account tier not found: " + tierId));
        return AccountTierResponse.from(tier);
    }

    @Transactional(readOnly = true)
    public AccountTierResponse getTierByCode(String code) {
        AccountTier tier = tierRepository.findByCode(code)
                .orElseThrow(() -> new AccountTierNotFoundException("Account tier not found: " + code));
        return AccountTierResponse.from(tier);
    }

    @Transactional(readOnly = true)
    public List<AccountTierResponse> getAllTiers() {
        return tierRepository.findAll().stream()
                .map(AccountTierResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public Page<AccountTierResponse> getAllTiersPaged(Pageable pageable) {
        return tierRepository.findAll(pageable).map(AccountTierResponse::from);
    }

    @Transactional(readOnly = true)
    public List<AccountTierResponse> getActiveTiersByType(AccountType accountType) {
        return tierRepository.findByAccountTypeAndIsActiveTrue(accountType).stream()
                .map(AccountTierResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public AccountTierResponse getEffectiveTier(AccountType accountType, String tierCode, LocalDate date) {
        AccountTier tier = tierRepository.findEffectiveTierByCode(tierCode, date)
                .orElseThrow(() -> new AccountTierNotFoundException(
                        "No effective tier found for code '" + tierCode + "' on date " + date));
        return AccountTierResponse.from(tier);
    }

    @Transactional(readOnly = true)
    public List<AccountTierResponse> getEffectiveTiersByType(AccountType accountType, LocalDate date) {
        return tierRepository.findEffectiveTiersByType(accountType, date).stream()
                .map(AccountTierResponse::from)
                .toList();
    }

    // ─── Fee Schedule CRUD ───

    @Transactional
    public FeeScheduleResponse createFeeSchedule(FeeScheduleRequest request) {
        log.info("Creating fee schedule: code={}, tier={}", request.getCode(), request.getAccountTierId());

        // Validate
        if (request.getCode() == null || request.getCode().isBlank()) {
            throw new InvalidTierConfigurationException("Fee schedule code is required");
        }
        if (request.getAccountTierId() == null) {
            throw new InvalidTierConfigurationException("Account tier is required for fee schedule");
        }
        if (request.getFeeType() == null) {
            throw new InvalidTierConfigurationException("Fee type is required");
        }
        if (request.getCalculationType() == null) {
            throw new InvalidTierConfigurationException("Calculation type is required");
        }

        // Check for duplicate code
        if (feeScheduleRepository.existsByCode(request.getCode())) {
            throw new InvalidTierConfigurationException(
                    "Fee schedule with code '" + request.getCode() + "' already exists");
        }

        // Verify tier exists
        AccountTier tier = tierRepository.findById(request.getAccountTierId())
                .orElseThrow(() -> new AccountTierNotFoundException(
                        "Account tier not found: " + request.getAccountTierId()));

        FeeSchedule fee = request.toEntity();
        fee.setAccountTier(tier);
        fee = feeScheduleRepository.save(fee);

        log.info("Created fee schedule: id={}, code={}", fee.getId(), fee.getCode());
        return FeeScheduleResponse.from(fee);
    }

    @Transactional
    public FeeScheduleResponse updateFeeSchedule(Long feeId, FeeScheduleRequest request) {
        log.info("Updating fee schedule: id={}", feeId);

        FeeSchedule fee = feeScheduleRepository.findById(feeId)
                .orElseThrow(() -> new AccountTierNotFoundException("Fee schedule not found: " + feeId));

        // Update fields
        fee.setName(request.getName());
        fee.setDescription(request.getDescription());
        fee.setFeeType(request.getFeeType());
        fee.setCalculationType(request.getCalculationType());
        fee.setFixedAmount(request.getFixedAmount());
        fee.setPercentageRate(request.getPercentageRate());
        fee.setMinFee(request.getMinFee());
        fee.setMaxFee(request.getMaxFee());
        fee.setCurrency(request.getCurrency());
        fee.setEffectiveFrom(request.getEffectiveFrom());
        fee.setEffectiveTo(request.getEffectiveTo());
        fee.setIsActive(request.getIsActive());

        fee = feeScheduleRepository.save(fee);
        log.info("Updated fee schedule: id={}", feeId);
        return FeeScheduleResponse.from(fee);
    }

    @Transactional(readOnly = true)
    public FeeScheduleResponse getFeeScheduleById(Long feeId) {
        FeeSchedule fee = feeScheduleRepository.findById(feeId)
                .orElseThrow(() -> new AccountTierNotFoundException("Fee schedule not found: " + feeId));
        return FeeScheduleResponse.from(fee);
    }

    @Transactional(readOnly = true)
    public FeeScheduleResponse getFeeScheduleByCode(String code) {
        FeeSchedule fee = feeScheduleRepository.findByCode(code)
                .orElseThrow(() -> new AccountTierNotFoundException("Fee schedule not found: " + code));
        return FeeScheduleResponse.from(fee);
    }

    @Transactional(readOnly = true)
    public List<FeeScheduleResponse> getFeeSchedulesByTier(Long tierId) {
        AccountTier tier = tierRepository.findById(tierId)
                .orElseThrow(() -> new AccountTierNotFoundException("Account tier not found: " + tierId));
        return feeScheduleRepository.findByAccountTierAndIsActiveTrue(tier).stream()
                .map(FeeScheduleResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<FeeScheduleResponse> getEffectiveFeesByTier(Long tierId, LocalDate date) {
        AccountTier tier = tierRepository.findById(tierId)
                .orElseThrow(() -> new AccountTierNotFoundException("Account tier not found: " + tierId));
        return feeScheduleRepository.findEffectiveFeesByTier(tier, date).stream()
                .map(FeeScheduleResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public Optional<FeeScheduleResponse> getEffectiveFeeByType(Long tierId, FeeSchedule.FeeType type, LocalDate date) {
        AccountTier tier = tierRepository.findById(tierId)
                .orElseThrow(() -> new AccountTierNotFoundException("Account tier not found: " + tierId));
        return feeScheduleRepository.findEffectiveFeeByTierAndType(tier, type, date)
                .map(FeeScheduleResponse::from);
    }

    // ─── Fee Calculation ───

    @Transactional(readOnly = true)
    public BigDecimal calculateFee(Long tierId, FeeSchedule.FeeType feeType, BigDecimal transactionAmount, LocalDate date) {
        Optional<FeeScheduleResponse> feeOpt = getEffectiveFeeByType(tierId, feeType, date);

        if (feeOpt.isEmpty()) {
            log.debug("No effective fee schedule found for tierId={}, type={}, date={}", tierId, feeType, date);
            return BigDecimal.ZERO;
        }

        // Get the fee schedule entity to calculate
        FeeSchedule fee = feeScheduleRepository.findById(feeOpt.get().getId())
                .orElseThrow(() -> new AccountTierNotFoundException("Fee schedule not found: " + feeOpt.get().getId()));
        return fee.calculateFee(transactionAmount);
    }

    @Transactional(readOnly = true)
    public BigDecimal calculateFee(AccountTier tier, FeeSchedule.FeeType feeType, BigDecimal transactionAmount, LocalDate date) {
        return calculateFee(tier.getId(), feeType, transactionAmount, date);
    }

    // ─── Validation Helpers ───

    private void validateTier(AccountTierRequest request) {
        if (request.getCode() == null || request.getCode().isBlank()) {
            throw new InvalidTierConfigurationException("Tier code is required");
        }
        if (request.getName() == null || request.getName().isBlank()) {
            throw new InvalidTierConfigurationException("Tier name is required");
        }
        if (request.getAccountType() == null) {
            throw new InvalidTierConfigurationException("Account type is required");
        }
        if (request.getEffectiveFrom() == null) {
            throw new InvalidTierConfigurationException("Effective from date is required");
        }
        if (request.getMinBalance() != null && request.getMinBalance().compareTo(BigDecimal.ZERO) < 0) {
            throw new InvalidTierConfigurationException("Minimum balance cannot be negative");
        }
        if (request.getMinOpeningDeposit() != null && request.getMinOpeningDeposit().compareTo(BigDecimal.ZERO) < 0) {
            throw new InvalidTierConfigurationException("Minimum opening deposit cannot be negative");
        }
        if (request.getAnnualInterestRate() != null && request.getAnnualInterestRate().compareTo(BigDecimal.ZERO) < 0) {
            throw new InvalidTierConfigurationException("Annual interest rate cannot be negative");
        }
        if (request.getEffectiveTo() != null && request.getEffectiveTo().isBefore(request.getEffectiveFrom())) {
            throw new InvalidTierConfigurationException("Effective to date cannot be before effective from date");
        }
    }

    private boolean hasOverlappingTier(AccountType accountType, LocalDate from, LocalDate to, Long excludeId) {
        List<AccountTier> existingTiers = tierRepository.findByAccountTypeAndIsActiveTrue(accountType);

        for (AccountTier existingTier : existingTiers) {
            if (excludeId != null && existingTier.getId().equals(excludeId)) {
                continue;
            }

            // Check if date ranges overlap
            LocalDate existingFrom = existingTier.getEffectiveFrom();
            LocalDate existingTo = existingTier.getEffectiveTo();

            if (existingTo != null && existingTo.isBefore(from)) {
                continue; // existing ends before new starts
            }
            if (to != null && to.isBefore(existingFrom)) {
                continue; // new ends before existing starts
            }

            // Overlap detected
            return true;
        }

        return false;
    }
}