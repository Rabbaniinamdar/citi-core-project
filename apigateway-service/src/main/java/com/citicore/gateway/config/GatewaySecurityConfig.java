package com.citicore.gateway.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.web.server.SecurityWebFilterChain;

@Configuration
public class GatewaySecurityConfig {

    @Bean
    public SecurityWebFilterChain securityWebFilterChain(
            ServerHttpSecurity http) {

        return http
                // Appropriate only for bearer-only authentication.
                .csrf(ServerHttpSecurity.CsrfSpec::disable)

                .authorizeExchange(exchange -> exchange

                        // Public authentication endpoints
                        .pathMatchers(HttpMethod.POST,
                                "/api/v1/auth/register",
                                "/api/v1/auth/login",
                                "/api/v1/auth/verify",
                                "/api/v1/auth/resend",
                                "/api/v1/auth/refresh-token",
                                "/api/v1/auth/forgot-password",
                                "/api/v1/auth/reset-password",
                                "/api/v1/auth/mfa/verify-challenge"
                        ).permitAll()

                        .pathMatchers(HttpMethod.GET,
                                "/actuator/health"
                        ).permitAll()

                        // Restrict privileged ledger operations
                        .pathMatchers("/api/v1/ledger/**")
                        .hasRole("ADMIN")

                        // All remaining APIs require authentication
                        .anyExchange().authenticated()
                )

                // Retain your JWT authentication configuration here.
                .build();
    }
}