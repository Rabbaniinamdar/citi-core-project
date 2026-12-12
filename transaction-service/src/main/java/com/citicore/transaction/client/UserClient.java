package com.citicore.transaction.client;

import com.citicore.transaction.config.FeignClientConfig;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

@FeignClient(name = "user-service", configuration = FeignClientConfig.class, fallbackFactory = UserClientFallback.class)
public interface UserClient {

    @GetMapping("/api/v1/users/kyc-status/{userId}")
    boolean getKycStatus(@PathVariable Long userId);

    @GetMapping("/api/v1/users/beneficiaries/verified/{userId}")
    boolean hasVerifiedBeneficiary(@PathVariable Long userId, @RequestParam String accountNumber, @RequestParam String ifscCode);
}