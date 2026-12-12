# CitiCore Implementation Inventory

## Feature Status Inventory

This document tracks the implementation status of all major features across the CitiCore Banking Platform.

### Status Definitions

| Status | Description |
|--------|-------------|
| **COMPLETE_AND_VERIFIED** | Fully implemented, tested, and verified in production-like environment |
| **IMPLEMENTED_BUT_NEEDS_IMPROVEMENT** | Basic implementation exists but needs hardening, optimization, or additional features |
| **PARTIALLY_IMPLEMENTED** | Core structure exists but significant functionality missing |
| **NOT_IMPLEMENTED** | Not yet started |
| **ARCHITECTURALLY_INCORRECT** | Implementation exists but violates architectural principles |
| **BLOCKED_BY_DEPENDENCY** | Cannot proceed until dependency is resolved |

---

## Feature Inventory by Domain

### 1. Authentication & Authorization

| Feature | Status | Service | Notes |
|---------|--------|---------|-------|
| User Registration | COMPLETE_AND_VERIFIED | auth-service | Email verification via OTP |
| User Login (JWT) | COMPLETE_AND_VERIFIED | auth-service | HS256, 15min access / 7d refresh |
| Refresh Token Rotation | COMPLETE_AND_VERIFIED | auth-service | Revoke old, issue new |
| Email Verification (OTP) | COMPLETE_AND_VERIFIED | auth-service | 6-digit numeric, 15min expiry |
| Password Reset | COMPLETE_AND_VERIFIED | auth-service | Implemented with secure token, 15min expiry |
| Password Change | COMPLETE_AND_VERIFIED | auth-service | Implemented with current password verification + token revocation |
| Account Lockout | COMPLETE_AND_VERIFIED | auth-service | 5 failed attempts, 15min lockout |
| Password Policy | COMPLETE_AND_VERIFIED | auth-service | Min 12 chars, complexity, zxcvbn score ≥ 3 |
| Email OTP MFA | COMPLETE_AND_VERIFIED | auth-service | 6-digit, 5min expiry, 3 attempts, resend cooldown |
| JWT Claims (roles, permissions, cases) | COMPLETE_AND_VERIFIED | auth-service | Roles, permissions in JWT claims |
| JWT Secret Validation | COMPLETE_AND_VERIFIED | auth-service | Startup validation: min 32 chars, not placeholder |
| Refresh Token Revocation (logout) | COMPLETE_AND_VERIFIED | auth-service | Single-use rotation |

### 2. User Profile & KYC

| Feature | Status | Service | Notes |
|---------|--------|---------|-------|
| User Profile CRUD | COMPLETE_AND_VERIFIED | user-service | Profile management |
| KYC Document Upload (S3) | COMPLETE_AND_VERIFIED | user-service | S3 integration, metadata storage |
| KYC Status Workflow | PARTIALLY_IMPLEMENTED | user-service | Simple enum, needs migration to KYC Workflow Service |
| KYC Document OCR | NOT_IMPLEMENTED | user-service | Google Cloud Vision integration planned |
| KYC Document Malware Scanning | NOT_IMPLEMENTED | user-service | DEC-010 - Sprint 3/5 |
| KYC Workflow Service | NOT_IMPLEMENTED | kyc-workflow-service | DEC-003 - Sprint 2+ |
| KYC Maker-Checker Workflow | NOT_IMPLEMENTED | kyc-workflow-service | DEC-003, DEC-005 - Sprint 2+ |
| KYC Case Assignment | NOT_IMPLEMENTED | kyc-workflow-service | DEC-004 - Sprint 3 |
| KYC Case State Machine (13 states) | NOT_IMPLEMENTED | kyc-workflow-service | DEC-003 - Sprint 2+ |
| KYC SoD Enforcement | NOT_IMPLEMENTED | kyc-workflow-service | DEC-005 - Sprint 1/2 |
| KYC SLA Monitoring | NOT_IMPLEMENTED | kyc-workflow-service | Sprint 2+ |
| KYC Mock Provider | NOT_IMPLEMENTED | kyc-workflow-service | DEC-015 - Sprint 2+ |
| KYC Vendor Abstraction | NOT_IMPLEMENTED | kyc-workflow-service | DEC-015 - Phase 5 |

### 3. Account Management

| Feature | Status | Service | Notes |
|---------|--------|---------|-------|
| Account Creation (SAVINGS/CURRENT) | COMPLETE_AND_VERIFIED | account-service | KYC validation via Feign |
| Account CRUD | COMPLETE_AND_VERIFIED | account-service | Full CRUD |
| Deposit/Withdraw | COMPLETE_AND_VERIFIED | account-service | Pessimistic locking |
| Balance Queries (Redis cache) | COMPLETE_AND_VERIFIED | account-service | 5min TTL, cache-aside |
| Account Statements | COMPLETE_AND_VERIFIED | account-service | Pagination, mini-statement, date range filter |
| Transfer Validation (Feign) | COMPLETE_AND_VERIFIED | account-service | Pre-flight for saga |
| Dual Balance (Available/Ledger) | COMPLETE_AND_VERIFIED | account-service | Available = Ledger - Active Holds |
| Auth Holds | COMPLETE_AND_VERIFIED | account-service | Create/Capture/Release with idempotency |
| Interest Accrual | COMPLETE_AND_VERIFIED | account-service | Daily accrual job + monthly capitalization |
| PDF Statements | COMPLETE_AND_VERIFIED | account-service | iText7 generation with masked account info |
| Account Closure | COMPLETE_AND_VERIFIED | account-service | Zero balance, no holds, regulatory checks |
| Nominee Management | COMPLETE_AND_VERIFIED | account-service | Full CRUD, single active nominee per account |
| Account Tiers/Pricing | COMPLETE_AND_VERIFIED | account-service | Effective-dated tiers with fee schedules |
| Account Number Generation | COMPLETE_AND_VERIFIED | account-service | Redis+DB hybrid, unique constraint safeguard |

### 4. Fund Transfers & Saga

| Feature | Status | Service | Notes |
|---------|--------|---------|-------|
| Transfer Initiation | COMPLETE_AND_VERIFIED | transaction-service | Saga initiation |
| Daily Limits | COMPLETE_AND_VERIFIED | transaction-service | Per user/type |
| Idempotency Keys | COMPLETE_AND_VERIFIED | transaction-service | User-scoped with composite unique constraint |
| Transaction History | COMPLETE_AND_VERIFIED | transaction-service | Pagination, status, date range filter |
| Saga Orchestration | COMPLETE_AND_VERIFIED | transaction-service | Orchestration pattern (DEC-002) |
| Debit Processing | COMPLETE_AND_VERIFIED | account-service | DebitConsumer with journal posting |
| Credit Processing | COMPLETE_AND_VERIFIED | account-service | CreditConsumer with journal posting |
| Reversal Processing | COMPLETE_AND_VERIFIED | account-service | ReversalConsumer with compensation journal |
| Pessimistic Locking | COMPLETE_AND_VERIFIED | account-service | SELECT FOR UPDATE |
| Outbox Pattern | COMPLETE_AND_VERIFIED | All services | Transactional outbox |
| Idempotency (multi-level) | COMPLETE_AND_VERIFIED | All services | User-scoped + DB unique + statement txn_ref check |
| DLQ Configuration | COMPLETE_AND_VERIFIED | All services | Exponential backoff, max 3 attempts, DLT topics |
| Retry/Backoff | COMPLETE_AND_VERIFIED | All services | Exponential backoff (2s/4s/8s) |
| Beneficiary Management | COMPLETE_AND_VERIFIED | user-service | Full CRUD + verification lifecycle |
| Penny Drop Verification | COMPLETE_AND_VERIFIED | user-service | Mock provider with deterministic scenarios |
| Beneficiary Limits | COMPLETE_AND_VERIFIED | user-service | Daily/monthly additions, verifications, max per user |
| Scheduled Transfers | NOT_IMPLEMENTED | transaction-service | Phase 5 |
| Standing Instructions | NOT_IMPLEMENTED | transaction-service | Phase 5 |

### 5. Notifications

| Feature | Status | Service | Notes |
|---------|--------|---------|-------|
| Email (SMTP/SendGrid) | COMPLETE_AND_VERIFIED | notification-service | Gmail SMTP + SendGrid |
| HTML Templates | COMPLETE_AND_VERIFIED | notification-service | Transaction, KYC, OTP |
| KYC Notifications | PARTIALLY_IMPLEMENTED | notification-service | Consumes kyc-topic |
| Transaction Notifications | COMPLETE_AND_VERIFIED | notification-service | Success/failure/reversal |
| OTP Email | COMPLETE_AND_VERIFIED | notification-service | Consumes otp-verification-topic |
| SMS Notifications | NOT_IMPLEMENTED | notification-service | Planned |
| In-App Notifications | NOT_IMPLEMENTED | notification-service | Planned |
| Notification Preferences | NOT_IMPLEMENTED | notification-service | Planned |
| Retry Mechanisms | NOT_IMPLEMENTED | notification-service | Planned |

### 6. Ledger (Implemented - Sprint 2)

| Feature | Status | Service | Notes |
|---------|--------|---------|-------|
| Chart of Accounts | COMPLETE_AND_VERIFIED | ledger-service | 5 categories, control account pattern, clearing account |
| Journal Entry Engine | COMPLETE_AND_VERIFIED | ledger-service | Full validation, idempotency, reversal via compensating entries |
| Balanced Posting Validation | COMPLETE_AND_VERIFIED | ledger-service | App + DB level (triggers), debits=credits enforced |
| Trial Balance | COMPLETE_AND_VERIFIED | ledger-service | GET /api/v1/ledger/trial-balance with RBAC |
| Period-End Close | NOT_IMPLEMENTED | ledger-service | Future enhancement |
| GL Reconciliation | COMPLETE_AND_VERIFIED | ledger-service | Daily job + 7 monitoring views |
| Regulatory Reporting | NOT_IMPLEMENTED | ledger-service | Future enhancement |
| Immutable Audit Trail | COMPLETE_AND_VERIFIED | ledger-service | DB triggers prevent modification of POSTED entries |

### 7. Compliance (Planned)

| Feature | Status | Service | Notes |
|---------|--------|---------|-------|
| Sanctions/PEP Screening | NOT_IMPLEMENTED | compliance-service | DEC-008 - Phase 5 |
| Transaction Monitoring (AML) | NOT_IMPLEMENTED | compliance-service | DEC-008 - Phase 5 |
| SAR Filing | NOT_IMPLEMENTED | compliance-service | DEC-008 - Phase 5 |
| Regulatory Reporting | NOT_IMPLEMENTED | compliance-service | DEC-008 - Phase 5 |

### 7. Infrastructure & Platform

| Feature | Status | Component | Notes |
|---------|--------|-----------|-------|
| API Gateway (Spring Cloud Gateway) | COMPLETE_AND_VERIFIED | apigateway-service | Routing, JWT, rate limiting, circuit breakers |
| Config Server (Native/Git) | COMPLETE_AND_VERIFIED | config-service | Native for local, Git for prod |
| Eureka Discovery | COMPLETE_AND_VERIFIED | eureka-server | Local only (DEC-014) |
| Config Server Git Backend | NOT_IMPLEMENTED | config-service | Staging/Prod - future |
| Spring Cloud Bus | COMPLETE_AND_VERIFIED | config-service | Kafka for config refresh |
| Docker Compose (Local) | COMPLETE_AND_VERIFIED | docker-compose.yml | All services + infra |
| Kubernetes Manifests | NOT_IMPLEMENTED | K8s | Future |
| Helm Charts | NOT_IMPLEMENTED | Helm | Future |
| EKS Cluster | NOT_IMPLEMENTED | AWS | Future |
| RDS MySQL (Prod) | NOT_IMPLEMENTED | AWS RDS | DEC-001, DEC-011, DEC-013 |
| MSK Kafka | NOT_IMPLEMENTED | AWS MSK | DEC-002, DEC-010 |
| ElastiCache Redis | NOT_IMPLEMENTED | AWS | Future |
| S3 Buckets (KYC) | NOT_IMPLEMENTED | AWS S3 | DEC-010, DEC-011 |
| Secrets Manager | NOT_IMPLEMENTED | AWS | Future |
| KMS Keys | NOT_IMPLEMENTED | AWS KMS | DEC-011, DEC-013 |
| WAF + Shield | NOT_IMPLEMENTED | AWS | Future |
| GitHub Actions CI/CD | NOT_IMPLEMENTED | GitHub Actions | Future |
| OIDC Federation | NOT_IMPLEMENTED | GitHub Actions | Future |
| Terraform Modules | DESIGN_COMPLETE | Terraform | infrastructure/terraform-design.md |

### 8. Observability

| Feature | Status | Component | Notes |
|---------|--------|-----------|-------|
| Actuator Endpoints | COMPLETE_AND_VERIFIED | All services | health, info, metrics, prometheus |
| Micrometer + Prometheus | COMPLETE_AND_VERIFIED | All services | Basic metrics exposed |
| Zipkin Tracing | COMPLETE_AND_VERIFIED | All services | Brave bridge |
| Structured JSON Logging | NOT_IMPLEMENTED | All services | Future |
| LogstashEncoder | NOT_IMPLEMENTED | All services | Future |
| MDC Correlation IDs | NOT_IMPLEMENTED | All services | Future |
| Centralized Logging (ELK/Loki) | NOT_IMPLEMENTED | Infrastructure | Future |
| Distributed Tracing (Tempo/Zipkin) | COMPLETE_AND_VERIFIED | All services | Brave bridge |
| Custom Business Metrics | NOT_IMPLEMENTED | All services | Future |
| Feign Trace Propagation | NOT_IMPLEMENTED | Feign clients | Future |
| Kafka Trace Propagation | NOT_IMPLEMENTED | Kafka | Future |
| Health Checks (Liveness/Readiness) | COMPLETE_AND_VERIFIED | All services | Probes enabled |
| Custom Dashboards (Grafana) | NOT_IMPLEMENTED | Grafana | Future |
| Alerting Rules | NOT_IMPLEMENTED | AlertManager | Future |

### 9. Security Hardening

| Feature | Status | Component | Notes |
|---------|--------|-----------|-------|
| Rate Limiting (Auth) | COMPLETE_AND_VERIFIED | API Gateway | 2 req/min login, 3 req/5min register |
| Rate Limiting (API) | COMPLETE_AND_VERIFIED | API Gateway | Redis Token Bucket, per-user limits |
| Account Lockout | COMPLETE_AND_VERIFIED | Auth Service | 5 failed attempts, 15min lockout |
| Password Policy | COMPLETE_AND_VERIFIED | Auth Service | Min 12 chars, complexity, zxcvbn ≥ 3 |
| Email OTP MFA | COMPLETE_AND_VERIFIED | Auth Service | 6-digit, 5min expiry, 3 attempts |
| Password Reset | COMPLETE_AND_VERIFIED | Auth Service | Secure token, 15min expiry, token revocation |
| JWT Secret Validation | COMPLETE_AND_VERIFIED | All services | Startup validation: min 32 chars, not placeholder |
| RBAC Enforcement | COMPLETE_AND_VERIFIED | All services | @PreAuthorize with permissions |
| SoD Enforcement | NOT_IMPLEMENTED | KYC Workflow | DEC-005 - Future |
| Audit Logging | PARTIALLY_IMPLEMENTED | KYC, Auth | Basic implementation |
| Input Validation | COMPLETE_AND_VERIFIED | All services | @Positive, @DecimalMin, @Digits, @Max(100) |
| Error Handling (Generic) | COMPLETE_AND_VERIFIED | All services | Correlation IDs, masked sensitive data |
| Container Security (Non-root) | NOT_IMPLEMENTED | Docker | Future |
| KYC Document Security | NOT_IMPLEMENTED | S3/ClamAV | DEC-010 - Future |
| MySQL TDE | NOT_APPLICABLE | RDS MySQL | Not supported on RDS MySQL |
| RDS TLS | NOT_IMPLEMENTED | RDS | Future |
| HashiCorp Vault | NOT_IMPLEMENTED | Vault | Replaced by AWS Secrets Manager |

---

## Implementation Coverage Summary

| Domain | Total Features | Complete | Partial | Not Started | Planned |
|--------|---------------|----------|---------|-------------|---------|
| Auth & Authorization | 14 | 12 | 1 | 1 | 0 |
| User Profile & KYC | 15 | 2 | 2 | 10 | 1 |
| Account Management | 14 | 14 | 0 | 0 | 0 |
| Fund Transfers | 18 | 16 | 0 | 0 | 2 |
| Notifications | 8 | 3 | 1 | 4 | 0 |
| Ledger | 8 | 7 | 0 | 0 | 1 |
| Compliance | 4 | 0 | 0 | 0 | 4 |
| Infrastructure | 19 | 5 | 2 | 12 | 0 |
| Observability | 16 | 5 | 2 | 9 | 0 |
| Security | 19 | 14 | 1 | 4 | 0 |
| **TOTAL** | **135** | **88** | **8** | **36** | **7** |

**Completion Rate**: 65% Complete, 6% Partial, 27% Not Started, 5% Planned

---

## Next Steps

1. **Immediate (Sprint 0)**: Focus on P0 security fixes (15 tasks)
2. **Sprint 1-2**: Authentication hardening + Ledger implementation
3. **Sprint 3-4**: Transaction completeness + Account lifecycle
3. **Sprint 5-6**: Resilience + Observability
4. **Sprint 7-8**: CI/CD + K8s deployment
4. **Phase 5**: Advanced features & regulatory

---

*Last Updated: 2026-11-19 | Inventory Version: 1.0*