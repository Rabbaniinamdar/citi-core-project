package com.citicore.account.service;

import com.citicore.account.entity.AccountStatement;
import com.citicore.account.repository.AccountRepository;
import com.citicore.account.repository.AccountStatementRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
@Slf4j
public class StatementService {

    private final AccountRepository accountRepository;
    private final AccountStatementRepository accountStatementRepository;

    @Transactional(readOnly = true)
    public Page<AccountStatement> getStatement(
            String accountNumber,
            Long userId,
            LocalDate startDate,
            LocalDate endDate,
            int page,
            int size) {

        // 1. Validate date range
        if (startDate != null && endDate != null
                && startDate.isAfter(endDate)) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Start date cannot be after end date"
            );
        }

        // 2. Verify account ownership
        boolean accountExists =
                accountRepository.existsByAccountNumberAndUserId(
                        accountNumber,
                        userId
                );

        if (!accountExists) {
            log.warn(
                    "Account not found or unauthorized access: accountNumber={}, userId={}",
                    accountNumber,
                    userId
            );

            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Account not found"
            );
        }

        // 3. Convert dates into timestamp boundaries
        LocalDateTime startDateTime = startDate != null
                ? startDate.atStartOfDay()
                : null;

        LocalDateTime endDateTimeExclusive = endDate != null
                ? endDate.plusDays(1).atStartOfDay()
                : null;

        // 4. Configure pagination and sorting
        Pageable pageable = PageRequest.of(
                page,
                size,
                Sort.by(
                        Sort.Order.desc("transactionDate"),
                        Sort.Order.desc("id")
                )
        );

        // 5. Fetch paginated statement records
        Page<AccountStatement> statementPage =
                accountStatementRepository.findStatement(
                        accountNumber,
                        startDateTime,
                        endDateTimeExclusive,
                        pageable
                );

        log.info(
                "Statement retrieved: accountNumber={}, totalElements={}, totalPages={}",
                accountNumber,
                statementPage.getTotalElements(),
                statementPage.getTotalPages()
        );

        return statementPage;
    }
}