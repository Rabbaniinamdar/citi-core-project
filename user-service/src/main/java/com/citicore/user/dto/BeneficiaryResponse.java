package com.citicore.user.dto;

import com.citicore.user.entity.Beneficiary;
import lombok.*;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BeneficiaryResponse {

    private Long id;
    private String nickname;
    private String accountNumber;
    private String ifscCode;
    private String beneficiaryName;
    private Beneficiary.VerificationStatus verificationStatus;
    private String verificationProviderRef;
    private LocalDateTime verificationTimestamp;
    private String verificationFailureReason;
    private Boolean active;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    public static BeneficiaryResponse from(Beneficiary beneficiary) {
        return BeneficiaryResponse.builder()
                .id(beneficiary.getId())
                .nickname(beneficiary.getNickname())
                .accountNumber(beneficiary.getAccountNumber())
                .ifscCode(beneficiary.getIfscCode())
                .beneficiaryName(beneficiary.getBeneficiaryName())
                .verificationStatus(beneficiary.getVerificationStatus())
                .verificationProviderRef(beneficiary.getVerificationProviderRef())
                .verificationTimestamp(beneficiary.getVerificationTimestamp())
                .verificationFailureReason(beneficiary.getVerificationFailureReason())
                .active(beneficiary.getActive())
                .createdAt(beneficiary.getCreatedAt())
                .updatedAt(beneficiary.getUpdatedAt())
                .build();
    }
}