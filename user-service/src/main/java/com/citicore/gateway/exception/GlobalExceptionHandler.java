package com.citicore.gateway.exception;

import com.citicore.gateway.dto.ApiResponse;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.validation.FieldError;

import java.util.*;
import java.util.UUID;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ApiResponse<?>> handleConstraintViolation(
            ConstraintViolationException ex) {

        String correlationId = UUID.randomUUID().toString().substring(0, 8);

        List<String> errors = new ArrayList<>();

        for (ConstraintViolation<?> violation : ex.getConstraintViolations()) {
            errors.add(
                    violation.getPropertyPath() + " : " + violation.getMessage()
            );
        }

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

    @ExceptionHandler(BeneficiaryNotFoundException.class)
    public ResponseEntity<ApiResponse<?>> handleBeneficiaryNotFound(
            BeneficiaryNotFoundException ex) {

        String correlationId = UUID.randomUUID().toString().substring(0, 8);
        log.warn("Beneficiary not found [correlationId={}]: {}", correlationId, ex.getMessage());

        return buildError("BENEFICIARY_NOT_FOUND", "Beneficiary not found", HttpStatus.NOT_FOUND, correlationId);
    }

    @ExceptionHandler(DuplicateBeneficiaryException.class)
    public ResponseEntity<ApiResponse<?>> handleDuplicateBeneficiary(
            DuplicateBeneficiaryException ex) {

        String correlationId = UUID.randomUUID().toString().substring(0, 8);
        log.warn("Duplicate beneficiary [correlationId={}]: {}", correlationId, ex.getMessage());

        return buildError("DUPLICATE_BENEFICIARY", "Beneficiary already exists", HttpStatus.BAD_REQUEST, correlationId);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiResponse<?>> handleIllegalArg(
            IllegalArgumentException ex) {

        String correlationId = UUID.randomUUID().toString().substring(0, 8);
        log.warn("Illegal argument [correlationId={}]: {}", correlationId, ex.getMessage());

        return buildError("INVALID_ARGUMENT", ex.getMessage(), HttpStatus.BAD_REQUEST, correlationId);
    }

    @ExceptionHandler(RuntimeException.class)
    public ResponseEntity<ApiResponse<?>> handleRuntimeException(RuntimeException ex) {

        String correlationId = UUID.randomUUID().toString().substring(0, 8);
        log.warn("Runtime exception [correlationId={}]: {}", correlationId, ex.getMessage());

        return buildError("BAD_REQUEST", ex.getMessage(), HttpStatus.BAD_REQUEST, correlationId);
    }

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