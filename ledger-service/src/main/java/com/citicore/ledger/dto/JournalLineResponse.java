package com.citicore.ledger.dto;

import com.citicore.ledger.entity.JournalLine;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class JournalLineResponse {

    private Long id;
    private String accountCode;
    private String accountName;
    private JournalLine.Direction direction;
    private BigDecimal amount;
    private Integer lineSequence;
    private String customerAccountNumber;
    private String description;
    private LocalDateTime createdAt;
}