package com.citicore.config;

import com.citicore.config.webhook.WebhookSecurityFilter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Config Server security configuration.
 *
 * The encrypt/decrypt endpoints are the only actuator endpoints that accept
 * POST bodies and must not be left unauthenticated. This filter chain locks
 * them down. All other endpoints are read-only and are left open so that
 * microservices can resolve configuration without a shared secret.
 *
 * The Config Server must NOT be publicly reachable. It is exposed only to
 * authorized clients through the approved network and authentication design
 * (see documentation/engineering/configuration-management.md).
 *
 * The webhook endpoint requires special handling:
 * - It needs CSRF exemption for GitHub webhook delivery
 * - It requires HMAC signature validation via WebhookSecurityFilter
 * - It must not expose configuration retrieval publicly
 */
@Configuration
public class SecurityConfig {

    @Value("${CONFIG_WEBHOOK_SECRET:}")
    private String webhookSecret;

    @Bean
    SecurityFilterChain configServerFilterChain(HttpSecurity http) throws Exception {
        http
            .securityMatcher(
                request -> request.getRequestURI().startsWith("/encrypt")
                    || request.getRequestURI().startsWith("/decrypt")
                    || request.getRequestURI().startsWith("/actuator/webhook")
            )
            .authorizeHttpRequests(authz -> authz
                .requestMatchers("/actuator/webhook").permitAll()
                .anyRequest().denyAll()
            )
            .csrf(csrf -> csrf
                .ignoringRequestMatchers("/encrypt", "/decrypt", "/actuator/webhook")
            );

        // Add webhook security filter before Spring Security's filters
        if (webhookSecret != null && !webhookSecret.isEmpty()) {
            http.addFilterBefore(webhookSecurityFilter(), org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter.class);
        }

        return http.build();
    }

    @Bean
    public WebhookSecurityFilter webhookSecurityFilter() {
        WebhookSecurityFilter filter = new WebhookSecurityFilter();
        return filter;
    }

    @Bean
    public FilterRegistrationBean<WebhookSecurityFilter> webhookFilterRegistration() {
        WebhookSecurityFilter filter = webhookSecurityFilter();
        FilterRegistrationBean<WebhookSecurityFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
        registration.addUrlPatterns("/actuator/webhook");
        return registration;
    }
}