package com.citicore.auth.validator;

import com.nulabinc.zxcvbn.Strength;
import com.nulabinc.zxcvbn.Zxcvbn;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import org.springframework.stereotype.Component;

@Component
public class StrongPasswordValidator implements ConstraintValidator<StrongPassword, String> {

    private static final Zxcvbn zxcvbn = new Zxcvbn();
    private int minScore;

    @Override
    public void initialize(StrongPassword constraintAnnotation) {
        this.minScore = constraintAnnotation.minScore();
    }

    @Override
    public boolean isValid(String password, ConstraintValidatorContext context) {
        if (password == null || password.isEmpty()) {
            return false; // @NotBlank will handle empty case
        }

        Strength strength = zxcvbn.measure(password);
        int score = strength.getScore(); // 0-4

        if (score < minScore) {
            // Disable default message and add custom one with details
            context.disableDefaultConstraintViolation();
            context.buildConstraintViolationWithTemplate(
                    String.format("Password is too weak (score: %d/4). %s. %s",
                            score,
                            strength.getFeedback().getWarning(),
                            String.join(" ", strength.getFeedback().getSuggestions()))
            ).addConstraintViolation();
            return false;
        }

        return true;
    }
}