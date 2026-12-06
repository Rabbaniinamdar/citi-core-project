package com.citicore.gateway.entity;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.*;

import java.time.LocalDateTime;

/**
 * Beneficiary entity for fund transfer recipients.
 * Owned by the authenticated user (authUserId).
 * Each beneficiary can be verified via penny drop verification.
 */
@Entity
@Table(name = "beneficiaries",
        indexes = {
                @Index(name = "idx_beneficiary_auth_user", columnList = "auth_user_id"),
                @Index(name = "idx_beneficiary_account", columnList = "account_number"),
                @Index(name = "idx_beneficiary_status", columnList = "verification_status"),
                @Index(name = "idx_beneficiary_active", columnList = "active")
        },
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_beneficiary_owner_account",
                        columnNames = {"auth_user_id", "account_number", "ifsc_code"})
        })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Beneficiary {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * References the user in auth-service (auth_users.id).
     * Unique ownership - one user per beneficiary record.
     */
    @Column(name = "auth_user_id", nullable = false)
    private Long authUserId;

    @NotBlank(message = "Beneficiary nickname is required")
    @Column(name = "nickname", nullable = false, length = 100)
    private String nickname;

    @NotBlank(message = "Account number is required")
    @Column(name = "account_number", nullable = false, length = 30)
    private String accountNumber;

    @NotBlank(message = "IFSC code is required")
    @Pattern(regexp = "^[A-Z]{4}0[A-Z0-9]{6}$", message = "Invalid IFSC code format")
    @Column(name = "ifsc_code", nullable = false, length = 11)
    private String ifscCode;

    @Column(name = "beneficiary_name", length = 100)
    private String beneficiaryName;

    @Enumerated(EnumType.STRING)
    @Column(name = "verification_status", nullable = false)
    private VerificationStatus verificationStatus = VerificationStatus.PENDING_VERIFICATION;

    @Column(name = "verification_provider_ref", length = 100)
    private String verificationProviderRef;

    @Column(name = "verification_timestamp")
    private LocalDateTime verificationTimestamp;

    @Column(name = "verification_failure_reason", columnDefinition = "TEXT")
    private String verificationFailureReason;

    @Column(name = "active", nullable = false)
    private Boolean active = true;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @Version
    private Long version;

    @PrePersist
    public void onCreate() {
        this.createdAt = LocalDateTime.now();
    }

    @PreUpdate
    public void onUpdate() {
        this.updatedAt = LocalDateTime.now();
    }

    public enum VerificationStatus {
        PENDING_VERIFICATION,
        VERIFICATION_IN_PROGRESS,
        VERIFIED,
        VERIFICATION_FAILED
    }
}