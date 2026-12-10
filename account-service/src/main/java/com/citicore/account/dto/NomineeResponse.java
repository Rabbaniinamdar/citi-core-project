package com.citicore.account.dto;

import com.citicore.account.entity.Nominee;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class NomineeResponse {

    private Long id;
    private String accountNumber;
    private Long authUserId;
    private String nomineeName;
    private String nomineeRelationship;
    private LocalDate nomineeDob;
    private String nomineeAddress;
    private String nomineeContact;
    private String nomineeEmail;
    private String nomineeIdType;
    private String nomineeIdNumber;
    private Boolean isActive;
    private BigDecimal percentageShare;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    public static NomineeResponse from(Nominee nominee) {
        return NomineeResponse.builder()
                .id(nominee.getId())
                .accountNumber(nominee.getAccountNumber())
                .authUserId(nominee.getAuthUserId())
                .nomineeName(nominee.getNomineeName())
                .nomineeRelationship(nominee.getNomineeRelationship())
                .nomineeDob(nominee.getNomineeDob())
                .nomineeAddress(nominee.getNomineeAddress())
                .nomineeContact(nominee.getNomineeContact())
                .nomineeEmail(nominee.getNomineeEmail())
                .nomineeIdType(nominee.getNomineeIdType())
                .nomineeIdNumber(nominee.getNomineeIdNumber())
                .isActive(nominee.getIsActive())
                .percentageShare(nominee.getPercentageShare())
                .createdAt(nominee.getCreatedAt())
                .updatedAt(nominee.getUpdatedAt())
                .build();
    }
}