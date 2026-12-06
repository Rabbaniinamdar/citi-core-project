package com.citicore.gateway.verification;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Mock beneficiary verification provider for local development and testing.
 *
 * This provider simulates penny drop verification without calling real banking APIs.
 * It uses deterministic logic based on account number patterns for predictable test results.
 *
 * DO NOT USE IN PRODUCTION - disabled by @Profile("local") annotation.
 *
 * Supported synthetic scenarios:
 * - Account ending in "0001" -> SUCCESS (verified name returned)
 * - Account ending in "0002" -> FAILURE (invalid account)
 * - Account ending in "0003" -> FAILURE (invalid IFSC)
 * - Account ending in "0004" -> FAILURE (name mismatch)
 * - Account ending in "0005" -> TIMEOUT (provider timeout simulation)
 * - Account ending in "0006" -> FAILURE (permanent failure)
 * - All other accounts -> SUCCESS with generated name
 */
@Component
@Profile("local")
@Slf4j
public class MockBeneficiaryVerificationProvider implements BeneficiaryVerificationProvider {

    private static final BigDecimal PENNY_DROP_AMOUNT = new BigDecimal("1.00");
    private final Random random = new Random();
    private final ConcurrentHashMap<String, VerificationResult> verificationCache = new ConcurrentHashMap<>();

    @Value("${citicore.beneficiary.verification.mock.enabled:true}")
    private boolean mockEnabled;

    @Value("${citicore.beneficiary.verification.mock.penny-drop-amount:1.00}")
    private BigDecimal pennyDropAmount;

    @Override
    public VerificationResult verifyBeneficiary(String accountNumber, String ifscCode, BigDecimal amount) {
        if (!mockEnabled) {
            log.warn("Mock verification provider called but mock is disabled");
            return VerificationResult.failure("Mock provider disabled", "MOCK_DISABLED");
        }

        String cacheKey = accountNumber + "|" + ifscCode + "|" + amount;

        // Check cache for idempotency
        VerificationResult cached = verificationCache.get(cacheKey);
        if (cached != null) {
            log.info("Returning cached verification result for account={}, ifsc={}",
                    maskAccount(accountNumber), ifscCode);
            return cached;
        }

        log.info("Performing mock penny drop verification for account={}, ifsc={}, amount={}",
                maskAccount(accountNumber), ifscCode, amount);

        // Simulate network delay
        try {
            Thread.sleep(random.nextInt(200) + 50); // 50-250ms
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }

        VerificationResult result = determineVerificationResult(accountNumber, ifscCode, amount);

        // Cache the result for idempotency
        verificationCache.put(cacheKey, result);

        log.info("Mock verification completed for account={}: success={}",
                maskAccount(accountNumber), result.isSuccess());

        return result;
    }

    @Override
    public VerificationResult verifyBeneficiaryNameMatch(String accountNumber, String ifscCode, String expectedName) {
        if (!mockEnabled) {
            return VerificationResult.failure("Mock provider disabled", "MOCK_DISABLED");
        }

        String cacheKey = "name-match|" + accountNumber + "|" + ifscCode + "|" + expectedName;
        VerificationResult cached = verificationCache.get(cacheKey);
        if (cached != null) {
            return cached;
        }

        log.info("Performing mock name match verification for account={}, expectedName={}",
                maskAccount(accountNumber), expectedName);

        try {
            Thread.sleep(random.nextInt(150) + 50);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }

        VerificationResult result = determineNameMatchResult(accountNumber, ifscCode, expectedName);
        verificationCache.put(cacheKey, result);

        return result;
    }

    @Override
    public String getProviderName() {
        return "MOCK_PENNY_DROP";
    }

    private VerificationResult determineVerificationResult(String accountNumber, String ifscCode, BigDecimal amount) {
        String last4 = accountNumber.length() >= 4 ? accountNumber.substring(accountNumber.length() - 4) : accountNumber;

        // Invalid IFSC format
        if (!ifscCode.matches("^[A-Z]{4}0[A-Z0-9]{6}$")) {
            return VerificationResult.failure("Invalid IFSC code format", "INVALID_IFSC");
        }

        // Test scenarios based on last 4 digits
        switch (last4) {
            case "0001": // Success case
                return VerificationResult.success(
                        "MOCK-" + System.currentTimeMillis(),
                        "Test Beneficiary " + accountNumber,
                        amount
                );
            case "0002": // Invalid account 
                return VerificationResult.failure("Account not found", "INVALID_ACCOUNT");
            case "0003": // Invalid IFSC (already checked above, but for specific IFSC pattern)
                return VerificationResult.failure("Invalid IFSC for bank", "INVALID_IFSC_BANK");
            case "0004": // Name mismatch (will be handled in name match)
                return VerificationResult.success(
                        "MOCK-" + System.currentTimeMillis(),
                        "Different Name " + accountNumber,
                        amount
                );
            case "0005": // Timeout simulation
                try {
                    Thread.sleep(5000); // 5 second delay
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return VerificationResult.failure("Provider timeout", "PROVIDER_TIMEOUT");
            case "0006": // Permanent failure
                return VerificationResult.failure("Bank system unavailable", "PROVIDER_UNAVAILABLE");
            default: // Default success
                return VerificationResult.success(
                        "MOCK-" + System.currentTimeMillis(),
                        "Test Beneficiary " + accountNumber,
                        amount
                );
        }
    }

    private VerificationResult determineNameMatchResult(String accountNumber, String ifscCode, String expectedName) {
        String last4 = accountNumber.length() >= 4 ? accountNumber.substring(accountNumber.length() - 4) : accountNumber;

        if (!ifscCode.matches("^[A-Z]{4}0[A-Z0-9]{6}$")) {
            return VerificationResult.failure("Invalid IFSC code format", "INVALID_IFSC");
        }

        if ("0004".equals(last4)) {
            // Name mismatch scenario
            return VerificationResult.failure("Beneficiary name does not match", "NAME_MISMATCH");
        }

        // Success - name matches (we use the expected name as verified)
        return VerificationResult.success(
                "MOCK-NAME-" + System.currentTimeMillis(),
                expectedName,
                BigDecimal.ZERO
        );
    }

    private String maskAccount(String accountNumber) {
        if (accountNumber.length() <= 4) {
            return "****";
        }
        return "****" + accountNumber.substring(accountNumber.length() - 4);
    }

    /**
     * Clear the verification cache (useful for testing).
     */
    public void clearCache() {
        verificationCache.clear();
        log.info("Mock verification cache cleared");
    }
}