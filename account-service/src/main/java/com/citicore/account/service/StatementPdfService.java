package com.citicore.account.service;

import com.citicore.account.dto.StatementRequest;
import com.citicore.account.entity.Account;
import com.citicore.account.entity.AccountStatement;
import com.citicore.account.exception.AccountNotFoundException;
import com.citicore.account.repository.AccountRepository;
import com.citicore.account.repository.AccountStatementRepository;
import com.itextpdf.kernel.colors.ColorConstants;
import com.itextpdf.kernel.pdf.PdfDocument;
import com.itextpdf.kernel.pdf.PdfWriter;
import com.itextpdf.layout.Document;
import com.itextpdf.layout.element.Cell;
import com.itextpdf.layout.element.Paragraph;
import com.itextpdf.layout.element.Table;
import com.itextpdf.layout.properties.TextAlignment;
import com.itextpdf.layout.properties.UnitValue;
import com.itextpdf.layout.properties.VerticalAlignment;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class StatementPdfService {

    private final AccountRepository accountRepository;
    private final AccountStatementRepository statementRepository;

    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("dd MMM yyyy");
    private static final DateTimeFormatter DATETIME_FORMATTER = DateTimeFormatter.ofPattern("dd MMM yyyy HH:mm:ss");

    /**
     * Generate a PDF account statement for a given date range.
     *
     * @param request Statement request with account number and date range
     * @param authUserId Authenticated user ID for ownership verification
     * @return PDF document as byte array
     */
    @Transactional(readOnly = true)
    public byte[] generateStatementPdf(StatementRequest request, Long authUserId) {
        log.info("Generating PDF statement for account: {}, period: {} to {}",
                request.getAccountNumber(), request.getStartDate(), request.getEndDate());

        // Verify account ownership
        Account account = accountRepository.findByAccountNumber(request.getAccountNumber())
                .orElseThrow(() -> new AccountNotFoundException("Account not found: " + request.getAccountNumber()));

        if (!account.getAuthUserId().equals(authUserId)) {
            throw new com.citicore.account.exception.UnauthorizedAccountAccessException(
                    "Unauthorized: account does not belong to user " + authUserId);
        }

        // Fetch statements for the date range
        LocalDateTime startDateTime = request.getStartDate().atStartOfDay();
        LocalDateTime endDateTime = request.getEndDate().atTime(23, 59, 59);

        List<AccountStatement> statements = statementRepository
                .findByAccountNumberAndDateRange(
                        request.getAccountNumber(),
                        startDateTime.toLocalDate(),
                        endDateTime.toLocalDate());

        // Calculate opening balance (balance before the first transaction in the period)
        BigDecimal openingBalance = calculateOpeningBalance(request.getAccountNumber(), startDateTime);

        // Generate PDF
        return generatePdf(account, statements, openingBalance, request.getStartDate(), request.getEndDate());
    }

    /**
     * Generate PDF statement as byte array.
     */
    private byte[] generatePdf(Account account, List<AccountStatement> statements,
                                BigDecimal openingBalance, LocalDate startDate, LocalDate endDate) {
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            PdfWriter writer = new PdfWriter(baos);
            PdfDocument pdfDoc = new PdfDocument(writer);
            Document document = new Document(pdfDoc);

            // Add header
            addHeader(document);

            // Add account info
            addAccountInfo(document, account);

            // Add statement period
            addStatementPeriod(document, startDate, endDate);

            // Add transactions table
            addTransactionsTable(document, statements);

            // Add summary
            addSummary(document);

            document.close();
            return baos.toByteArray();
        } catch (Exception e) {
            log.error("Failed to generate PDF statement: {}", e.getMessage(), e);
            throw new RuntimeException("Failed to generate PDF statement", e);
        }
    }

    private void addHeader(Document document) {
        // Bank name
        Paragraph bankName = new Paragraph("CitiCore Bank")
                .setFontSize(24)
                .setBold()
                .setTextAlignment(TextAlignment.CENTER)
                .setMarginBottom(5);
        document.add(bankName);

        // Statement title
        Paragraph title = new Paragraph("Account Statement")
                .setFontSize(16)
                .setBold()
                .setTextAlignment(TextAlignment.CENTER)
                .setMarginBottom(20);
        document.add(title);
    }

    private void addAccountInfo(Document document, Account account) {
        Table table = new Table(UnitValue.createPercentArray(new float[]{1, 3}))
                .useAllAvailableWidth()
                .setMarginBottom(20);

        addInfoRow(table, "Account Number", maskAccountNumber(account.getAccountNumber()));
        addInfoRow(table, "Account Type", account.getAccountType().name());
        addInfoRow(table, "Account Status", account.getStatus().name());
        addInfoRow(table, "Current Balance", "₹" + account.getBalance().setScale(2));
        addInfoRow(table, "Available Balance", "₹" + account.getAvailableBalance().setScale(2));

        document.add(table);
    }

    private void addInfoRow(Table table, String label, String value) {
        Cell labelCell = new Cell()
                .add(new Paragraph(label).setBold().setFontSize(10))
                .setBorder(com.itextpdf.layout.borders.Border.NO_BORDER)
                .setPadding(5);
        Cell valueCell = new Cell()
                .add(new Paragraph(value).setFontSize(10))
                .setBorder(com.itextpdf.layout.borders.Border.NO_BORDER)
                .setPadding(5);
        table.addCell(labelCell);
        table.addCell(valueCell);
    }

    private void addStatementPeriod(Document document, LocalDate startDate, LocalDate endDate) {
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("dd MMMM yyyy");
        Paragraph period = new Paragraph("Statement Period: " + startDate.format(formatter) + " to " + endDate.format(formatter))
                .setFontSize(12)
                .setBold()
                .setTextAlignment(TextAlignment.CENTER)
                .setMarginBottom(15);
        document.add(period);
    }

    private void addTransactionsTable(Document document, List<AccountStatement> statements) {
        if (statements.isEmpty()) {
            Paragraph noTxns = new Paragraph("No transactions for the selected period.")
                    .setFontSize(12)
                    .setTextAlignment(TextAlignment.CENTER)
                    .setMarginTop(20);
            document.add(noTxns);
            return;
        }

        Table table = new Table(UnitValue.createPercentArray(new float[]{1.5F, 1.5F, 2.0F, 1.5F, 1.5F, 2.0F}))
                .useAllAvailableWidth()
                .setMarginTop(10)
                .setMarginBottom(10);

        // Header
        String[] headers = {"Date", "Time", "Description", "Debit (₹)", "Credit (₹)", "Balance (₹)"};
        for (String header : headers) {
            Cell headerCell = new Cell()
                    .add(new Paragraph(header).setBold().setFontSize(9))
                    .setBackgroundColor(ColorConstants.LIGHT_GRAY)
                    .setTextAlignment(TextAlignment.CENTER)
                    .setVerticalAlignment(VerticalAlignment.MIDDLE)
                    .setPadding(5);
            table.addHeaderCell(headerCell);
        }

        // Data rows
        for (AccountStatement stmt : statements) {
            table.addCell(new Cell().add(new Paragraph(stmt.getCreatedAt().format(DATE_FORMATTER)).setFontSize(8)).setPadding(4));
            table.addCell(new Cell().add(new Paragraph(stmt.getCreatedAt().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss"))).setFontSize(8)).setPadding(4));
            table.addCell(new Cell().add(new Paragraph(stmt.getDescription()).setFontSize(8)).setPadding(4));

            String debit = stmt.getTransactionType() == com.citicore.account.entity.TransactionType.DEBIT
                    ? "₹" + stmt.getAmount().setScale(2) : "";
            String credit = stmt.getTransactionType() == com.citicore.account.entity.TransactionType.CREDIT
                    ? "₹" + stmt.getAmount().setScale(2) : "";

            table.addCell(new Cell().add(new Paragraph(debit).setFontSize(8)).setTextAlignment(TextAlignment.RIGHT).setPadding(4));
            table.addCell(new Cell().add(new Paragraph(credit).setFontSize(8)).setTextAlignment(TextAlignment.RIGHT).setPadding(4));
            table.addCell(new Cell().add(new Paragraph("₹" + stmt.getBalanceAfterTxn().setScale(2)).setFontSize(8)).setTextAlignment(TextAlignment.RIGHT).setPadding(4));
        }

        document.add(table);
    }

    private void addSummary(Document document) {
        Paragraph footer = new Paragraph()
                .add(new Paragraph("\n"))
                .add(new Paragraph("This is a computer-generated statement and does not require a signature.")
                        .setFontSize(8)
                        .setItalic()
                        .setTextAlignment(TextAlignment.CENTER))
                .add(new Paragraph("CitiCore Bank - Confidential")
                        .setFontSize(8)
                        .setTextAlignment(TextAlignment.CENTER));
        document.add(footer);
    }

    private BigDecimal calculateOpeningBalance(String accountNumber, LocalDateTime since) {
        // Find the last statement before the start date
        // This is a simplified implementation - in production, you'd use the balance from the
        // last statement before the start date
        return BigDecimal.ZERO; // Simplified for now
    }

    private String maskAccountNumber(String accountNumber) {
        if (accountNumber.length() <= 4) {
            return "****";
        }
        return "****" + accountNumber.substring(accountNumber.length() - 4);
    }
    
}