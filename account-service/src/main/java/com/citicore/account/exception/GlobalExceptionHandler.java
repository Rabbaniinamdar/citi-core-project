package com.citicore.account.exception;

import com.citicore.account.dto.ApiResponse;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.validation.FieldError;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    // =========================
    // VALIDATION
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
    @ExceptionHandler(AccountNotFoundException.class)
    public ResponseEntity<ApiResponse<?>> handleAccountNotFound(
            AccountNotFoundException ex) {

        String correlationId = UUID.randomUUID().toString().substring(0, 8);
        log.warn("Account not found [correlationId={}]: {}", correlationId, ex.getMessage());

        return build("ACCOUNT_NOT_FOUND", "Account not found", HttpStatus.NOT_FOUND, correlationId);
    }

    @ExceptionHandler(InsufficientBalanceException.class)
    public ResponseEntity<ApiResponse<?>> handleInsufficient(
            InsufficientBalanceException ex) {

        String correlationId = UUID.randomUUID().toString().substring(0, 8);
        log.warn("Insufficient balance [correlationId={}]: {}", correlationId, ex.getMessage());

        return build("INSUFFICIENT_BALANCE", "Insufficient balance", HttpStatus.BAD_REQUEST, correlationId);
    }

    @ExceptionHandler(MinimumBalanceViolationException.class)
    public ResponseEntity<ApiResponse<?>> handleMinBalance(
            MinimumBalanceViolationException ex) {

        String correlationId = UUID.randomUUID().toString().substring(0, 8);
        log.warn("Minimum balance violation [correlationId={}]: {}", correlationId, ex.getMessage());

        return build("MINIMUM_BALANCE_VIOLATION", "Minimum balance violation", HttpStatus.BAD_REQUEST, correlationId);
    }

    @ExceptionHandler(DuplicateAccountException.class)
    public ResponseEntity<ApiResponse<?>> handleDuplicate(
            DuplicateAccountException ex) {

        String correlationId = UUID.randomUUID().toString().substring(0, 8);
        log.warn("Duplicate account [correlationId={}]: {}", correlationId, ex.getMessage());

        return build("DUPLICATE_ACCOUNT", "Account already exists", HttpStatus.BAD_REQUEST, correlationId);
    }

    // =========================
    // GENERIC
    // =========================
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<?>> handleGeneric(Exception ex) {

        String correlationId = UUID.randomUUID().toString().substring(0, 8);
        log.error("Internal server error [correlationId={}]: {}", correlationId, ex.getMessage(), ex);

        return build("INTERNAL_SERVER_ERROR", "Something went wrong", HttpStatus.INTERNAL_SERVER_ERROR, correlationId);
    }

    private ResponseEntity<ApiResponse<?>> build(
            String code, String message, HttpStatus status, String correlationId) {

        return ResponseEntity
                .status(status)
                .body(ApiResponse.failure(code, message, correlationId));
    }
}