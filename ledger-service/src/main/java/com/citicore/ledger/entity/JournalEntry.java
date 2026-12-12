package com.citicore.ledger.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "journal_entries",
        indexes = {
                @Index(name = "idx_journal_entry_txn_ref", columnList = "txn_ref"),
                @Index(name = "idx_journal_entry_status", columnList = "status"),
                @Index(name = "idx_journal_entry_accounting_date", columnList = "accounting_date"),
                @Index(name = "idx_journal_entry_correlation_id", columnList = "correlation_id"),
                @Index(name = "idx_journal_entry_source_service", columnList = "source_service")
        })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class JournalEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "journal_ref", unique = true, nullable = false, length = 100)
    private String journalRef;

    @Column(name = "txn_ref", nullable = false, length = 100)
    private String txnRef;

    @Column(name = "posting_identity", unique = true, nullable = false, length = 150)
    private String postingIdentity;

    @Column(name = "event_type", nullable = false, length = 50)
    private String eventType;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    @Builder.Default
    private JournalStatus status = JournalStatus.DRAFT;

    @Column(name = "accounting_date", nullable = false)
    private LocalDate accountingDate;

    @Column(name = "currency", nullable = false, length = 3)
    @Builder.Default
    private String currency = "INR";

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    @Column(name = "original_journal_ref", length = 100)
    private String originalJournalRef;

    @Column(name = "correlation_id", length = 100)
    private String correlationId;

    @Column(name = "source_service", nullable = false, length = 50)
    private String sourceService;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "posted_at")
    private LocalDateTime postedAt;

    @Column(name = "posted_by", length = 100)
    private String postedBy;

    @OneToMany(mappedBy = "journalEntry", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default
    private List<JournalLine> lines = new ArrayList<>();

    @UpdateTimestamp
    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    public enum JournalStatus {
        DRAFT, POSTED, REVERSED
    }

    public void addLine(JournalLine line) {
        line.setJournalEntry(this);
        line.setLineSequence(this.lines.size() + 1);
        this.lines.add(line);
    }

    public BigDecimal getTotalDebits() {
        return lines.stream()
                .filter(l -> l.getDirection() == JournalLine.Direction.DEBIT)
                .map(JournalLine::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public BigDecimal getTotalCredits() {
        return lines.stream()
                .filter(l -> l.getDirection() == JournalLine.Direction.CREDIT)
                .map(JournalLine::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public boolean isBalanced() {
        return getTotalDebits().compareTo(getTotalCredits()) == 0;
    }

    public boolean hasMinimumLines() {
        return lines.size() >= 2;
    }
}