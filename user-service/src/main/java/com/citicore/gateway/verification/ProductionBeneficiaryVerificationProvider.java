package com.citicore.gateway.verification;

import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Production beneficiary verification provider.
 *
 * This is a placeholder for the real external provider integration.
 * When a real banking verification provider (e.g., NPCI, Razorpay, Setu, etc.)
 * is integrated, this class should be implemented with the actual API calls.
 *
 * Current status: NOT IMPLEMENTED - requires external provider contract.
 *
 * Integration requirements:
 * 1. Provider API credentials (client ID, secret, certificates)
 * 2. Provider API endpoints (penny drop, name match)
 * 3. Request/response format (JSON, XML, ISO 20022, etc.)
 * 4. Authentication mechanism (OAuth2, mTLS, API key, etc.)
 * 5. Error handling and retry logic
 * 6. Rate limiting compliance
 * 7. Audit logging requirements
 *
 * This class is disabled by default (@Profile("!local")).
 * It should be enabled only when a real provider is configured.
 */
@Component
@Profile("!local")
@Slf4j
public class ProductionBeneficiaryVerificationProvider implements BeneficiaryVerificationProvider {

    @Override
    public VerificationResult verifyBeneficiary(String accountNumber, String ifscCode, BigDecimal amount) {
        log.error("Production verification provider called but not implemented for account={}", maskAccount(accountNumber));

        // In production, this would:
        // 1. Call external provider API (HTTP/gRPC)
        // 2. Handle authentication (OAuth2, mTLS, API key)
        // 3. Send penny drop request
        // 4. Poll or webhook for result
        // 5. Parse response and return VerificationResult

        return VerificationResult.failure(
                "Production verification provider not implemented",
                "PROVIDER_NOT_CONFIGURED");
    }

    @Override
    public VerificationResult verifyBeneficiaryNameMatch(String accountNumber, String ifscCode, String expectedName) {
        log.error("Production name match verification not implemented for account={}", maskAccount(accountNumber));

        return VerificationResult.failure(
                "Production verification provider not implemented",
                "PROVIDER_NOT_CONFIGURED");
    }

    @Override
    public String getProviderName() {
        return "PRODUCTION_PROVIDER";
    }

    private String maskAccount(String accountNumber) {
        if (accountNumber.length() <= 4) {
            return "****";
        }
        return "****" + accountNumber.substring(accountNumber.length() - 4);
    }
}