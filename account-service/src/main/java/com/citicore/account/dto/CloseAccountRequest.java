package com.citicore.account.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.*;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CloseAccountRequest {

    @NotBlank(message = "Closure reason is required")
    @Size(max = 500, message = "Closure reason must not exceed 500 characters")
    private String closureReason;
}