package com.citicore.transaction.client;

import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.stereotype.Component;

@Component
public class UserClientFallback implements FallbackFactory<UserClient> {

    @Override
    public UserClient create(Throwable cause) {
        return new UserClient() {
            @Override
            public boolean getKycStatus(Long userId) {
                // Fail-closed: never treat customer as KYC verified when service is unavailable
                throw new IllegalStateException(
                    "User service unavailable — cannot verify KYC status for user " + userId +
                    ". Fail-closed policy: KYC check denied. Cause: " + cause.getMessage(),
                    cause
                );
            }

            @Override
            public boolean hasVerifiedBeneficiary(Long userId, String accountNumber, String ifscCode) {
                // Fail-closed: never treat beneficiary as verified when service is unavailable
                throw new IllegalStateException(
                    "User service unavailable — cannot verify beneficiary for user " + userId +
                    ", account " + accountNumber + ", IFSC " + ifscCode +
                    ". Fail-closed policy: beneficiary verification denied. Cause: " + cause.getMessage(),
                    cause
                );
            }
        };
    }
}