
package com.citicore.gateway.config;

import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.security.core.Authentication;
import reactor.core.publisher.Mono;

@Configuration
public class KeyResolverConfiguration {

    /**
     * Default rate limiter key resolver.
     * Identifies requests using the client's IP address.
     */
    @Bean
    @Primary
    public KeyResolver ipKeyResolver() {

        return exchange -> {

            var address = exchange.getRequest().getRemoteAddress();

            String ip = (address != null && address.getAddress() != null)
                    ? address.getAddress().getHostAddress()
                    : "unknown";

            return Mono.just(ip);
        };
    }

    /**
     * Authenticated user-based rate limiter.
     */
    @Bean
    public KeyResolver userKeyResolver() {

        return exchange -> exchange.getPrincipal()
                .ofType(Authentication.class)
                .map(Authentication::getName)
                .defaultIfEmpty("anonymous");
    }
}
