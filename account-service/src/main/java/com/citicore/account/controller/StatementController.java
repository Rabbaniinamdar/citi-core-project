package com.citicore.account.controller;

import com.citicore.account.dto.ApiResponse;
import com.citicore.account.dto.StatementRequest;
import com.citicore.account.entity.AccountStatement;
import com.citicore.account.service.StatementPdfService;
import com.citicore.account.service.StatementService;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1/accounts")
@RequiredArgsConstructor
@Slf4j
public class StatementController {

    private final StatementPdfService statementPdfService;
    private final StatementService statementService;
    /**
     * GET /api/v1/accounts/{accNo}/statement/pdf
     * Generate and download PDF account statement for a date range.
     */
    @GetMapping("/{accNo}/statement/pdf")
    public ResponseEntity<Resource> downloadStatementPdf(
            @PathVariable String accNo,
            @RequestParam LocalDate startDate,
            @RequestParam LocalDate endDate) {

        Long authUserId = getAuthUserId();
        log.info("PDF statement request: accNo={}, startDate={}, endDate={}, userId={}",
                accNo, startDate, endDate, authUserId);

        StatementRequest request = StatementRequest.builder()
                .accountNumber(accNo)
                .startDate(startDate)
                .endDate(endDate)
                .build();

        byte[] pdfBytes = statementPdfService.generateStatementPdf(
                request,
                getAuthUserId());

        String filename = "statement_" + accNo + "_" +
                startDate + "_to_" + endDate + ".pdf";

        ByteArrayResource resource = new ByteArrayResource(pdfBytes);

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentType(MediaType.APPLICATION_PDF)
                .contentLength(pdfBytes.length)
                .body(resource);
    }

   @GetMapping("/{accNo}/statement")
   public ResponseEntity<ApiResponse<Page<AccountStatement>>> getStatement(
        @PathVariable String accNo,
        @RequestParam(required = false)
        LocalDate startDate,
        @RequestParam(required = false)
        LocalDate endDate,
        @RequestParam(defaultValue = "0")
        @Min(0) int page,
        @RequestParam(defaultValue = "20")
        @Min(1) @Max(100) int size) {

    Long authUserId = getAuthUserId();

    log.info(
            "Statement request: accNo={}, startDate={}, endDate={}, page={}, size={}, userId={}",
            accNo, startDate, endDate, page, size, authUserId
    );

    Page<AccountStatement> statementPage =
            statementService.getStatement(
                    accNo,
                    authUserId,
                    startDate,
                    endDate,
                    page,
                    size
            );

    return ResponseEntity.ok(
            ApiResponse.success(
                    "Statement retrieved successfully",
                    statementPage
            )
    );
}

    private Long getAuthUserId() {
        return (Long) SecurityContextHolder.getContext().getAuthentication().getPrincipal();
    }
}