package com.citicore.config.webhook;

import com.citicore.config.webhook.request.CachedBodyHttpServletRequest;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.filter.OncePerRequestFilter;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;

/**
 * Security filter for validating GitHub webhook signatures.
 *
 * Validates the X-Hub-Signature-256 header using HMAC-SHA256 with the configured webhook secret.
 * Rejects requests with missing, invalid, or mismatched signatures.
 *
 * Environment variables:
 * - CONFIG_WEBHOOK_SECRET: GitHub webhook secret for HMAC validation
 * - CONFIG_WEBHOOK_REPOSITORY: Expected repository name (e.g., citicore-config)
 * - CONFIG_WEBHOOK_BRANCH: Expected branch for configuration changes (e.g., main or staging)
 */
public class WebhookSecurityFilter extends OncePerRequestFilter {

    @Value("${CONFIG_WEBHOOK_SECRET:}")
    private String webhookSecret;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {

        String signature = request.getHeader("X-Hub-Signature-256");

        if (signature == null || signature.isEmpty()) {
            logRejected(response, "Missing X-Hub-Signature-256 header");
            return;
        }

        byte[] body = request.getInputStream().readAllBytes();
        String payloadSignature = computeSignature(body);

        if (!constantTimeEquals(signature, payloadSignature)) {
            logRejected(response, "Invalid signature");
            return;
        }

        // Wrap request to cache body for downstream consumption
        HttpServletRequest cachedRequest = new CachedBodyHttpServletRequest(request, body);
        filterChain.doFilter(cachedRequest, response);
    }

    private String computeSignature(byte[] body) {
        if (webhookSecret == null || webhookSecret.isBlank()) {
            throw new IllegalStateException(
                    "Webhook secret is not configured");
        }

        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            SecretKeySpec keySpec = new SecretKeySpec(
                    webhookSecret.getBytes(StandardCharsets.UTF_8),
                    "HmacSHA256"
            );
            mac.init(keySpec);
            byte[] hash = mac.doFinal(body);
            return "sha256=" + HexFormat.of().formatHex(hash);

        } catch (Exception e) {
            throw new IllegalStateException(
                    "Failed to compute webhook signature", e);
        }
    }

    private boolean constantTimeEquals(String a, String b) {
        if (a.length() != b.length()) {
            return false;
        }
        int result = 0;
        for (int i = 0; i < a.length(); i++) {
            result |= a.charAt(i) ^ b.charAt(i);
        }
        return result == 0;
    }

    private void logRejected(HttpServletResponse response, String reason) throws IOException {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.getWriter().write("{\"error\":\"Webhook validation failed\",\"reason\":\"" + reason + "\"}");
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !"/actuator/webhook".equals(request.getRequestURI());
    }
}