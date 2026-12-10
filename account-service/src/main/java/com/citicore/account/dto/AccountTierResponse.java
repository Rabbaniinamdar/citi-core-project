package com.citicore.account.dto;

import com.citicore.account.entity.AccountTier;
import com.citicore.account.entity.AccountType;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AccountTierResponse {

    private Long id;
    private String code;
    private String name;
    private String description;
    private AccountType accountType;
    private BigDecimal minBalance;
    private BigDecimal minOpeningDeposit;
    private BigDecimal annualInterestRate;
    private LocalDate effectiveFrom;
    private LocalDate effectiveTo;
    private Boolean isActive;
    private Integer version;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    public static AccountTierResponse from(AccountTier tier) {
        return AccountTierResponse.builder()
                .id(tier.getId())
                .code(tier.getCode())
                .name(tier.getName())
                .description(tier.getDescription())
                .accountType(tier.getAccountType())
                .minBalance(tier.getMinBalance())
                .minOpeningDeposit(tier.getMinOpeningDeposit())
                .annualInterestRate(tier.getAnnualInterestRate())
                .effectiveFrom(tier.getEffectiveFrom())
                .effectiveTo(tier.getEffectiveTo())
                .isActive(tier.getIsActive())
                .version(tier.getVersion())
                .createdAt(tier.getCreatedAt())
                .updatedAt(tier.getUpdatedAt())
                .build();
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class PageResponse {
        private java.util.List<AccountTierResponse> content;
        private int page;
        private int size;
        private long totalElements;
        private int totalPages;

        public static PageResponse from(org.springframework.data.domain.Page<AccountTierResponse> page) {
            return PageResponse.builder()
                    .content(page.getContent())
                    .page(page.getNumber())
                    .size(page.getSize())
                    .totalElements(page.getTotalElements())
                    .totalPages(page.getTotalPages())
                    .build();
        }
    }
}