package com.citicore.transaction.exception;

import com.citicore.transaction.dto.ApiResponse;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.validation.FieldError;

import javax.security.auth.login.AccountNotFoundException;
import java.util.*;
import java.util.UUID;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    // =========================
    // VALIDATION ERRORS
    // =========================
    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ApiResponse<?>> handleConstraintViolation(
            ConstraintViolationException ex) {

        String correlationId = UUID.randomUUID().toString().substring(0, 8);

        List<String> errors = new ArrayList<>();

        ex.getConstraintViolations().forEach(v ->
                errors.add(v.getPropertyPath() + " : " + v.getMessage())
        );

        log.warn("Validation error [correlationId={}]: {}", correlationId, errors);

        return ResponseEntity.badRequest()
                .body(ApiResponse.failure("VALIDATION_ERROR", "Invalid request data", correlationId));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResponse<?>> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex) {

        String correlationId = UUID.randomUUID().toString().substring(0, 8);

        List<String> errors = new ArrayList<>();

        for (FieldError error : ex.getBindingResult().getFieldErrors()) {
            errors.add(error.getField() + " : " + error.getDefaultMessage());
        }

        log.warn("Validation error [correlationId={}]: {}", correlationId, errors);

        return ResponseEntity.badRequest()
                .body(ApiResponse.failure("VALIDATION_ERROR", "Invalid request data", correlationId));
    }

    // =========================
    // BUSINESS EXCEPTIONS
    // =========================
    @ExceptionHandler(DailyLimitExceededException.class)
    public ResponseEntity<ApiResponse<?>> handleDailyLimit(
            DailyLimitExceededException ex) {

        String correlationId = UUID.randomUUID().toString().substring(0, 8);
        log.warn("Daily limit exceeded [correlationId={}]: {}", correlationId, ex.getMessage());

        return buildError("DAILY_LIMIT_EXCEEDED", "Daily transaction limit exceeded", HttpStatus.BAD_REQUEST, correlationId);
    }

    @ExceptionHandler(InsufficientBalanceException.class)
    public ResponseEntity<ApiResponse<?>> handleInsufficient(
            InsufficientBalanceException ex) {

        String correlationId = UUID.randomUUID().toString().substring(0, 8);
        log.warn("Insufficient balance [correlationId={}]: {}", correlationId, ex.getMessage());

        return buildError("INSUFFICIENT_BALANCE", "Insufficient balance", HttpStatus.BAD_REQUEST, correlationId);
    }

    @ExceptionHandler(MinimumBalanceViolationException.class)
    public ResponseEntity<ApiResponse<?>> handleMinBalance(
            MinimumBalanceViolationException ex) {

        String correlationId = UUID.randomUUID().toString().substring(0, 8);
        log.warn("Minimum balance violation [correlationId={}]: {}", correlationId, ex.getMessage());

        return buildError("MINIMUM_BALANCE_VIOLATION", "Minimum balance violation", HttpStatus.BAD_REQUEST, correlationId);
    }

    @ExceptionHandler(AccountNotFoundException.class)
    public ResponseEntity<ApiResponse<?>> handleAccountNotFound(
            AccountNotFoundException ex) {

        String correlationId = UUID.randomUUID().toString().substring(0, 8);
        log.warn("Account not found [correlationId={}]: {}", correlationId, ex.getMessage());

        return buildError("ACCOUNT_NOT_FOUND", "Account not found", HttpStatus.NOT_FOUND, correlationId);
    }

    @ExceptionHandler(KycNotCompletedException.class)
    public ResponseEntity<ApiResponse<?>> handleKyc(
            KycNotCompletedException ex) {

        String correlationId = UUID.randomUUID().toString().substring(0, 8);
        log.warn("KYC not completed [correlationId={}]: {}", correlationId, ex.getMessage());

        return buildError("KYC_NOT_COMPLETED", "KYC verification required", HttpStatus.BAD_REQUEST, correlationId);
    }

    @ExceptionHandler(DuplicateAccountException.class)
    public ResponseEntity<ApiResponse<?>> handleDuplicate(
            DuplicateAccountException ex) {

        String correlationId = UUID.randomUUID().toString().substring(0, 8);
        log.warn("Duplicate account [correlationId={}]: {}", correlationId, ex.getMessage());

        return buildError("DUPLICATE_ACCOUNT", "Account already exists", HttpStatus.BAD_REQUEST, correlationId);
    }

    // =========================
    // GENERIC
    // =========================
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<?>> handleGeneric(Exception ex) {

        String correlationId = UUID.randomUUID().toString().substring(0, 8);
        log.error("Internal server error [correlationId={}]: {}", correlationId, ex.getMessage(), ex);

        return buildError("INTERNAL_SERVER_ERROR", "Something went wrong", HttpStatus.INTERNAL_SERVER_ERROR, correlationId);
    }

    private ResponseEntity<ApiResponse<?>> buildError(
            String code, String message, HttpStatus status, String correlationId) {

        return new ResponseEntity<>(
                ApiResponse.failure(code, message, correlationId),
                status
        );
    }
}