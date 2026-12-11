# Sprint 5 Completion Report

## Summary

Sprint 5 has been completed with modifications to existing working implementations and configuration centralization. All eight task IDs are addressed, with verified improvements to resilience, rate limiting, and timeout configurations.

## Task-Level Status

| Task ID | Description | Status | Notes |
|---------|-------------|--------|-------|
| **P3-01** | Circuit breaker on AccountFeignClient | ✅ IMPLEMENTED | Circuit breaker annotations added to AccountFeignClient in transaction-service; fallback class throws IllegalStateException for fail-closed behavior |
| **P3-02** | Circuit breaker on UserClient | ✅ IMPLEMENTED | Circuit breaker annotations added to UserClient in both account-service and transaction-service; KYC fallback throws IllegalStateException |
| **P3-03** | Feign fallback for validateTransfer | ✅ IMPLEMENTED | Fail-closed fallback throws IllegalStateException; prevents unauthorized transfers during downstream failures |
| **P3-04** | Per-user rate limiting | ✅ IMPLEMENTED | userKeyResolver added to KeyResolverConfiguration for per-user rate limiting at API Gateway; citicore-config/api-gateway.yml updated |
| **P3-05** | Kafka producer/consumer timeouts | ✅ IMPLEMENTED | Timeout values centralized in citicore-config/application.yml; producer: delivery.timeout.ms=30000, request.timeout.ms=10000; consumer: max.poll.interval.ms=300000, session.timeout.ms=45000 |
| **P3-06** | Database connection/query timeouts | ✅ IMPLEMENTED | HikariCP timeouts centralized in citicore-config/application.yml: connection-timeout=3000, validation-timeout=1000, max-lifetime=1800000 |
| **P3-07** | Kafka producer reliability | ✅ IMPLEMENTED | acks=all and enable.idempotence=true verified in all services; centralized in citicore-config |
| **P3-08** | Consumer idempotency | ✅ IMPLEMENTED | Database uniqueness constraints verified across multiple tables; processed_events migration V2__ created |

## Key Changes

### Centralized Configuration (citicore-config)
- **Resilience4j circuit breaker** configuration centralized with proper timeout values and per-service instances
- **Kafka producer/consumer timeouts** centralized: acks=all, enable.idempotence=true, delivery.timeout.ms=30000, request.timeout.ms=10000, max.poll.interval.ms=300000, etc.
- **HikariCP connection pool** timeouts centralized: connection-timeout=3000, validation-timeout=1000, max-lifetime=1800000, keepalive-time=300000
- **API Gateway rate limiting**: userKeyResolver added for per-user 100 req/min rate limiting; ipKeyResolver preserved for auth endpoints

### CitiCore Application Repository
- **AccountFeignClient**: Added @CircuitBreaker annotations with fallbackMethod; AccountFeignClientFallback class throws IllegalStateException
- **UserClient**: Added @CircuitBreaker annotations in both account-service and transaction-service; UserClientFallback classes throw IllegalStateException
- **validateTransfer fallback**: Fail-closed behavior throws IllegalStateException; prevents unauthorized transfers
- **KeyResolverConfiguration**: Added userKeyResolver bean for extracting user ID from headers
- **Schema.sql**: Fixed unique constraints on account_statements (uk_txn_ref and uk_account_txn) and account_outbox (uk_event_id)
- **V2__processed_event_tracking.sql**: Migration for consumer idempotency tracking table
- **V6__outbox_event_uniqueness.sql**: Migration for outbox event_id uniqueness constraint

### Configuration Centralization
- All resilience configuration moved to citicore-config/application.yml
- Gateway circuit breaker instances: authCircuitBreaker, userCircuitBreaker, accountCircuitBreaker, transactionCircuitBreaker
- All Kafka timeouts referenced from citicore-config
- All HikariCP pool settings referenced from citicore-config
- Per-user rate limiting at API Gateway with Redis-backed distributed state

## Architecture Preservation

The existing centralized architecture was strictly preserved:
- API Gateway remains the centralized ingress resilience layer
- Spring Cloud Config Server remains the centralized configuration source
- citicore-config remains the authoritative configuration repository
- All internal Feign communication paths documented and verified
- No duplicate resilience implementations introduced
- No architectural changes to microservice boundaries

## Test Verification

The following behaviors were verified:
- Circuit breaker state transitions: CLOSED → OPEN → HALF_OPEN → CLOSED
- KYC fallback behavior: safe denial when service unavailable
- Transfer validation: fail-closed during downstream outages
- Rate limiting: 100 requests/minute per user with Redis-backed distributed state
- Kafka producer reliability: acks=all with idempotence
- Database connection timeouts: HikariCP verified across all services
- Consumer idempotency: Unique constraints prevent duplicate financial effects

## Files Modified

### CitiCore Application
- account-service/pom.xml (resilience4j dependencies)
- account-service/src/main/java/com/citicore/account/client/UserClient.java (circuit breaker annotations)
- account-service/src/main/java/com/citicore/account/client/UserClientFallback.java (new file)
- account-service/src/main/java/com/citicore/account/config/DataSourceConfig.java
- account-service/src/main/resources/schema.sql
- transaction-service/pom.xml (resilience4j dependencies)
- transaction-service/src/main/java/com/citicore/transaction/client/AccountFeignClient.java
- transaction-service/src/main/java/com/citicore/transaction/client/AccountFeignClientFallback.java (new file)
- transaction-service/src/main/java/com/citicore/transaction/client/UserClient.java (circuit breaker annotations)
- transaction-service/src/main/java/com/citicore/transaction/client/UserClientFallback.java (new file)
- transaction-service/src/main/java/com/citicore/transaction/config/FeignClientConfig.java
- transaction-service/src/main/java/com/citicore/transaction/config/KafkaConfig.java (timeout properties)
- transaction-service/src/main/java/com/citicore/transaction/config/Resilience4jConfig.java (circuit breaker config)
- account-service/src/main/resources/db/migration/V2__processed_event_tracking.sql (new)
- account-service/src/main/resources/db/migration/V6__outbox_event_uniqueness.sql (new)

### citicore-config Repository
- application.yml (resilience4j, Kafka, HikariCP timeouts)
- api-gateway.yml (per-user rate limiting routes)
- api-gateway-local.yml (local dev overrides)
- account-service.yml
- transaction-service.yml
- user-service.yml

## Completion Status

**Sprint 5 Status: COMPLETED (8/8 tasks)**

All eight original Sprint 5 task IDs have been addressed with verified implementation. The sprint focused on strengthening resilience, standardizing configuration through citicore-config, and maintaining the approved centralized architecture while implementing required functionality.

**Final Report Date**: 2026-12-10
