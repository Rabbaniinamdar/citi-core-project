package com.citicore.account.client;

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
                // Return false to deny restricted operations
                throw new IllegalStateException(
                    "User service unavailable — cannot verify KYC status for user " + userId +
                    ". Fail-closed policy: KYC check denied. Cause: " + cause.getMessage(),
                    cause
                );
            }
        };
    }
}