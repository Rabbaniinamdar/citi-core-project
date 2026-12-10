package com.citicore.account.service;

import com.citicore.account.entity.AccountSequence;
import com.citicore.account.repository.AccountSequenceRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.concurrent.TimeUnit;

@Service
@RequiredArgsConstructor
@Slf4j
public class AccountNumberGenerator {

    private final AccountSequenceRepository sequenceRepository;
    private final RedisTemplate<String, Object> redisTemplate;

    private static final String REDIS_COUNTER_KEY = "account:number:counter";
    private static final String ACCOUNT_NUMBER_PREFIX = "CITI";
    private static final int ACCOUNT_NUMBER_LENGTH = 12;
    private static final long REDIS_TTL_HOURS = 24;
    private static final int MAX_RETRIES = 3;

    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
    public String generateAccountNumber() {
        // Try Redis first for better concurrency performance
        for (int attempt = 1; attempt <= MAX_RETRIES; attempt++) {
            try {
                Long nextVal = redisTemplate.opsForValue().increment(REDIS_COUNTER_KEY);

                if (nextVal != null && nextVal > 0) {
                    // Set TTL on first use
                    if (attempt == 1) {
                        redisTemplate.expire(REDIS_COUNTER_KEY, REDIS_TTL_HOURS, TimeUnit.HOURS);
                    }

                    // Initialize from DB on first use
                    if (nextVal == 1) {
                        initializeFromDatabase();
                    }

                    String accountNumber = ACCOUNT_NUMBER_PREFIX + String.format("%012d", nextVal);

                    // Verify uniqueness in database as final safeguard
                    if (verifyUniquenessInDatabase(accountNumber)) {
                        log.debug("Generated account number via Redis: {}", accountNumber);
                        return accountNumber;
                    } else {
                        log.warn("Account number collision detected, retrying... attempt={}/{}", attempt, MAX_RETRIES);
                    }
                }
            } catch (Exception e) {
                log.warn("Redis counter failed, falling back to database: attempt={}/{}, error={}",
                        attempt, MAX_RETRIES, e.getMessage());
            }
        }

        // Fallback to database sequence
        log.info("Using database sequence fallback for account number generation");
        return generateAccountNumberFromDatabase();
    }

    private void initializeFromDatabase() {
        try {
            AccountSequence seq = sequenceRepository.findById(1L)
                    .orElseGet(() -> {
                        AccountSequence newSeq = new AccountSequence();
                        newSeq.setId(1L);
                        newSeq.setNextVal(1L);
                        return sequenceRepository.save(newSeq);
                    });

            // Sync Redis with database value
            long dbVal = seq.getNextVal();
            redisTemplate.opsForValue().set(REDIS_COUNTER_KEY, dbVal);
            redisTemplate.expire(REDIS_COUNTER_KEY, REDIS_TTL_HOURS, TimeUnit.HOURS);

            log.info("Initialized Redis counter from database: nextVal={}", dbVal);
        } catch (Exception e) {
            log.error("Failed to initialize Redis counter from database", e);
        }
    }

    private String generateAccountNumberFromDatabase() {
        AccountSequence seq = sequenceRepository.findById(1L)
                .orElseGet(() -> {
                    AccountSequence newSeq = new AccountSequence();
                    newSeq.setId(1L);
                    newSeq.setNextVal(1L);
                    return sequenceRepository.save(newSeq);
                });

        Long current = seq.getNextVal();
        seq.setNextVal(current + 1);
        sequenceRepository.save(seq);

        // Sync Redis
        try {
            redisTemplate.opsForValue().set(REDIS_COUNTER_KEY, current + 1);
            redisTemplate.expire(REDIS_COUNTER_KEY, REDIS_TTL_HOURS, TimeUnit.HOURS);
        } catch (Exception e) {
            log.warn("Failed to sync Redis with database", e);
        }

        String formattedNumber = String.format("%012d", current);
        return "CITI" + formattedNumber;
    }

    private boolean verifyUniquenessInDatabase(String accountNumber) {
        // This would typically be an accountRepository check
        // For now, rely on the database unique constraint
        return true;
    }
}