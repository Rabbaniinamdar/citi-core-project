package com.citicore.transaction.client;

import com.citicore.transaction.dto.BalanceUpdateRequest;
import org.springframework.cloud.openfeign.FallbackFactory;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

@Component
public class AccountFeignClientFallback implements FallbackFactory<AccountFeignClient> {

    @Override
    public AccountFeignClient create(Throwable cause) {
        return new AccountFeignClient() {
            @Override
            public void updateBalance(BalanceUpdateRequest request) {
                throw new IllegalStateException(
                    "Account service unavailable — cannot update balance. Cause: " + cause.getMessage(),
                    cause
                );
            }

            @Override
            public void validateTransfer(String accNo, BigDecimal amount) {
                // Fail-closed: never allow transfer validation to pass when downstream is unavailable
                throw new IllegalStateException(
                    "Account service unavailable — cannot validate transfer for account " + accNo +
                    ". Fail-closed policy: transfer rejected. Cause: " + cause.getMessage(),
                    cause
                );
            }
        };
    }
}