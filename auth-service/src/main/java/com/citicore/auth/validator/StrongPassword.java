package com.citicore.auth.validator;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Validates that a password meets minimum strength requirements using zxcvbn.
 * The password must score at least 3 out of 4 on the zxcvbn strength scale.
 * This ensures the password is not a commonly used or easily guessed password.
 */
@Constraint(validatedBy = StrongPasswordValidator.class)
@Target({ElementType.FIELD, ElementType.METHOD, ElementType.PARAMETER})
@Retention(RetentionPolicy.RUNTIME)
public @interface StrongPassword {

    String message() default "Password is too weak. Please choose a stronger password.";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    /**
     * Minimum zxcvbn score (0-4). Default is 3 (strong).
     * 0 = very weak, 1 = weak, 2 = fair, 3 = strong, 4 = very strong
     */
    int minScore() default 3;
}