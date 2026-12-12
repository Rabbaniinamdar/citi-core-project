package com.citicore.account.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "nominees",
        indexes = {
                @Index(name = "idx_nominee_account", columnList = "account_number"),
                @Index(name = "idx_nominee_user", columnList = "auth_user_id")
        })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Nominee {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "account_number", nullable = false, length = 20)
    private String accountNumber;

    @Column(name = "auth_user_id", nullable = false)
    private Long authUserId;

    @Column(name = "nominee_name", nullable = false, length = 100)
    private String nomineeName;

    @Column(name = "nominee_relationship", length = 50)
    private String nomineeRelationship;

    @Column(name = "nominee_dob")
    private LocalDate nomineeDob;

    @Column(name = "nominee_address", length = 500)
    private String nomineeAddress;

    @Column(name = "nominee_contact", length = 20)
    private String nomineeContact;

    @Column(name = "nominee_email", length = 100)
    private String nomineeEmail;

    @Column(name = "nominee_id_type", length = 50)
    private String nomineeIdType; // AADHAAR, PAN, PASSPORT, etc.

    @Column(name = "nominee_id_number", length = 50)
    private String nomineeIdNumber;

    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private Boolean isActive = true;

    @Column(name = "percentage_share", precision = 5, scale = 2)
    @Builder.Default
    private java.math.BigDecimal percentageShare = java.math.BigDecimal.valueOf(100.00);

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @Version
    private Long version;

    @PrePersist
    public void onCreate() {
        this.createdAt = LocalDateTime.now();
        this.updatedAt = LocalDateTime.now();
    }

    @PreUpdate
    public void onUpdate() {
        this.updatedAt = LocalDateTime.now();
    }
}