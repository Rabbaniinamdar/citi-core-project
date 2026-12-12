package com.citicore.account.dto;

import jakarta.validation.constraints.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class NomineeRequest {

    @NotBlank(message = "Account number is required")
    @Size(max = 20, message = "Account number must not exceed 20 characters")
    private String accountNumber;

    @NotBlank(message = "Nominee name is required")
    @Size(max = 100, message = "Nominee name must not exceed 100 characters")
    private String nomineeName;

    @Size(max = 50, message = "Relationship must not exceed 50 characters")
    private String nomineeRelationship;

    private LocalDate nomineeDob;

    @Size(max = 500, message = "Address must not exceed 500 characters")
    private String nomineeAddress;

    @Size(max = 20, message = "Contact must not exceed 20 characters")
    private String nomineeContact;

    @Size(max = 100, message = "Email must not exceed 100 characters")
    @Email(message = "Invalid email format")
    private String nomineeEmail;

    @Size(max = 50, message = "ID type must not exceed 50 characters")
    private String nomineeIdType; // AADHAAR, PAN, PASSPORT, etc.

    @Size(max = 50, message = "ID number must not exceed 50 characters")
    private String nomineeIdNumber;

    @DecimalMin(value = "0.01", message = "Percentage share must be greater than zero")
    @DecimalMax(value = "100.00", message = "Percentage share must not exceed 100%")
    @Digits(integer = 3, fraction = 2, message = "Percentage share must have at most 3 integer digits and 2 decimal places")
    @Builder.Default
    private BigDecimal percentageShare = BigDecimal.valueOf(100.00);
}