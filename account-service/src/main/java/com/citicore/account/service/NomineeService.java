package com.citicore.account.service;

import com.citicore.account.dto.NomineeRequest;
import com.citicore.account.dto.NomineeResponse;
import com.citicore.account.entity.Account;
import com.citicore.account.entity.Nominee;
import com.citicore.account.exception.AccountNotFoundException;
import com.citicore.account.exception.NomineeNotFoundException;
import com.citicore.account.repository.AccountRepository;
import com.citicore.account.repository.NomineeRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
@Slf4j
public class NomineeService {

    private final NomineeRepository nomineeRepository;
    private final AccountRepository accountRepository;

    /**
     * Add or update a nominee for an account.
     * Only one active nominee per account is allowed.
     */
    @Transactional
    public NomineeResponse addOrUpdateNominee(NomineeRequest request, Long authUserId) {
        log.info("Adding/updating nominee: account={}, name={}, userId={}",
                request.getAccountNumber(), request.getNomineeName(), authUserId);

        // Verify account ownership
        Account account = accountRepository.findByAccountNumber(request.getAccountNumber())
                .orElseThrow(() -> new AccountNotFoundException("Account not found: " + request.getAccountNumber()));

        if (!account.getAuthUserId().equals(authUserId)) {
            throw new com.citicore.account.exception.UnauthorizedAccountAccessException(
                    "Unauthorized: account does not belong to user " + authUserId);
        }

        // Check if nominee already exists for this account
        Optional<Nominee> existingNominee = nomineeRepository.findByAccountNumberAndIsActiveTrue(request.getAccountNumber());

        Nominee nominee;
        if (existingNominee.isPresent()) {
            // Update existing nominee
            nominee = existingNominee.get();
            nominee.setNomineeName(request.getNomineeName());
            nominee.setNomineeRelationship(request.getNomineeRelationship());
            nominee.setNomineeDob(request.getNomineeDob());
            nominee.setNomineeAddress(request.getNomineeAddress());
            nominee.setNomineeContact(request.getNomineeContact());
            nominee.setNomineeEmail(request.getNomineeEmail());
            nominee.setNomineeIdType(request.getNomineeIdType());
            nominee.setNomineeIdNumber(request.getNomineeIdNumber());
            nominee.setPercentageShare(request.getPercentageShare());
        } else {
            // Create new nominee
            nominee = Nominee.builder()
                    .accountNumber(request.getAccountNumber())
                    .authUserId(authUserId)
                    .nomineeName(request.getNomineeName())
                    .nomineeRelationship(request.getNomineeRelationship())
                    .nomineeDob(request.getNomineeDob())
                    .nomineeAddress(request.getNomineeAddress())
                    .nomineeContact(request.getNomineeContact())
                    .nomineeEmail(request.getNomineeEmail())
                    .nomineeIdType(request.getNomineeIdType())
                    .nomineeIdNumber(request.getNomineeIdNumber())
                    .percentageShare(request.getPercentageShare())
                    .isActive(true)
                    .build();
        }

        nomineeRepository.save(nominee);
        log.info("Nominee saved: id={}, account={}, name={}", nominee.getId(), request.getAccountNumber(), request.getNomineeName());

        return NomineeResponse.from(nominee);
    }

    /**
     * Get active nominee for an account.
     */
    @Transactional(readOnly = true)
    public NomineeResponse getNominee(String accountNumber, Long authUserId) {
        // Verify account ownership
        Account account = accountRepository.findByAccountNumber(accountNumber)
                .orElseThrow(() -> new AccountNotFoundException("Account not found: " + accountNumber));

        if (!account.getAuthUserId().equals(authUserId)) {
            throw new com.citicore.account.exception.UnauthorizedAccountAccessException(
                    "Unauthorized: account does not belong to user " + authUserId);
        }

        Nominee nominee = nomineeRepository.findByAccountNumberAndIsActiveTrue(accountNumber)
                .orElseThrow(() -> new NomineeNotFoundException("No active nominee found for account: " + accountNumber));

        return NomineeResponse.from(nominee);
    }

    /**
     * Get all nominees for an account (including inactive).
     */
    @Transactional(readOnly = true)
    public List<NomineeResponse> getAllNominees(String accountNumber, Long authUserId) {
        // Verify account ownership
        Account account = accountRepository.findByAccountNumber(accountNumber)
                .orElseThrow(() -> new AccountNotFoundException("Account not found: " + accountNumber));

        if (!account.getAuthUserId().equals(authUserId)) {
            throw new com.citicore.account.exception.UnauthorizedAccountAccessException(
                    "Unauthorized: account does not belong to user " + authUserId);
        }

        List<Nominee> nominees = nomineeRepository.findByAccountNumber(accountNumber);
        return nominees.stream().map(NomineeResponse::from).toList();
    }

    /**
     * Remove (deactivate) nominee for an account.
     */
    @Transactional
    public void removeNominee(String accountNumber, Long authUserId) {
        log.info("Removing nominee for account: {}, userId={}", accountNumber, authUserId);

        // Verify account ownership
        Account account = accountRepository.findByAccountNumber(accountNumber)
                .orElseThrow(() -> new AccountNotFoundException("Account not found: " + accountNumber));

        if (!account.getAuthUserId().equals(authUserId)) {
            throw new com.citicore.account.exception.UnauthorizedAccountAccessException(
                    "Unauthorized: account does not belong to user " + authUserId);
        }

        Nominee nominee = nomineeRepository.findByAccountNumberAndIsActiveTrue(accountNumber)
                .orElseThrow(() -> new NomineeNotFoundException("No active nominee found for account: " + accountNumber));

        nominee.setIsActive(false);
        nomineeRepository.save(nominee);

        log.info("Nominee deactivated: id={}, account={}", nominee.getId(), accountNumber);
    }
}