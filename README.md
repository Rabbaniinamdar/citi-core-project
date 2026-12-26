# CitiCore Banking Platform

A microservices-based digital banking platform built with Spring Boot 3.2.4, Java 17, and Spring Cloud 2023.0.3.

**This documentation is synchronized with the actual implemented code. All endpoints, configurations, and behaviors documented here match the current repository state.**

## Quick Links

- [Architecture Documentation](documentation/architecture/architecture.md) - Complete architecture documentation with 17 Mermaid diagrams
- [Implementation Roadmap](implementation/roadmap.md) - 20-week phased implementation plan
- [Local Development Guide](documentation/environments/local-development.md) - Get started natively on Windows/WSL2 (NO Docker required)
- [Production Deployment](documentation/environments/production-deployment.md) - AWS production infrastructure
- [Security & RBAC](documentation/security/rbac.md) - Role-based access control specification (9 roles, 28 permissions)
- [KYC Workflow](documentation/business-workflows/kyc-workflow.md) - Maker-checker KYC workflow
- [API Reference](documentation/api/documentation.md) - Comprehensive API documentation with OpenAPI specs
- [Postman Collections](documentation/postman/README.md) - Import-ready Postman collections for API testing
- [Configuration Management](documentation/engineering/configuration-management.md) - Spring Cloud Config, Git-backed config, runtime refresh
- [GitHub Webhook Integration](documentation/webhook-integration.md) - Complete webhook sequence diagram and setup instructions

## Architecture Overview

CitiCore is a microservices-based digital banking platform implementing:

- Customer onboarding with KYC maker-checker workflow
- Account lifecycle management (Savings/Current)
- Internal fund transfers with saga orchestration
- Double-entry general ledger (implemented)
- Comprehensive RBAC with 9 roles and 28 permissions
- Event-driven architecture with Kafka and Spring Cloud Bus
- Configuration management via Spring Cloud Config Server
- GitHub webhook integration for automated configuration refresh
- Email OTP-based MFA (no TOTP/authenticator apps)
- Transactional outbox pattern for reliable Kafka messaging

## Technology Stack

| Layer | Technology | Version | Notes |
|-------|------------|---------|-------|
| Language | Java | 17 | |
| Framework | Spring Boot | 3.2.4 | |
| Cloud | Spring Cloud | 2023.0.3 | |
| Database | MySQL | 8.0 | Native local; AWS RDS for production |
| Cache | Redis | 7 | |
| Messaging | Apache Kafka | 3.8 | Byte-array serializer for config events; String serializer for business events |
| Service Discovery | Eureka Server | - | Local; Kubernetes DNS for production |
| Gateway | Spring Cloud Gateway | - | Routes to microservices |
| Security | Spring Security, JWT | - | HMAC-SHA256 webhook validation |
| Observability | Micrometer, Prometheus, Grafana | - | Distributed tracing via Zipkin |
| Malware Scanning | ClamAV | - | Native Windows/WSL2 |

## Local Development - Native (NO Docker Required)

**CitiCore local development runs natively on Windows with WSL2 — no Docker is required.**

### Option A: Native Windows/WSL2 Setup (Recommended)

Prerequisites:
- JDK 17: `winget install --id Microsoft.OpenJDK.17 --exact`
- Maven: Included with IntelliJ or use `./mvnw`
- Git: Included with WSL2 Ubuntu
- PowerShell 5.1+/7: Pre-installed on Windows
- WSL2 with Ubuntu 22.04+: `wsl --install`
- IDE: IntelliJ IDEA 2023.3+ / VS Code 1.85+
- cloudflared (for webhooks): `winget install --id Cloudflare.cloudflared`

Infrastructure startup:
```powershell
# Run PowerShell as Administrator from project root
.\Start-CitiCoreInfra.ps1
```

Verify infrastructure:
```powershell
# Check all service ports
.\Start-CitiCoreInfra.ps1 -Status
```

Expected: All infrastructure ports reachable (MySQL 3306, Kafka 9092, Redis 6379, MinIO 9000, ClamAV 3310, Mailpit 1025/8025, Zipkin 9411, Eureka 8761, Config 8888)

### Option B: Docker Compose Setup

Alternative Docker Compose setup if preferred:

```bash
# Clone and configure
git clone <repository-url>
cd CitiCoreProject
cp .env.example .env.local
# Edit .env.local with your values

# Start infrastructure
docker compose up -d mysql redis kafka minio clamav mailpit eureka-server config-server

# Wait for health checks (30-60 seconds)
docker compose ps

# Start microservices
docker compose up -d auth-service user-service account-service transaction-service notification-service api-gateway

# Verify health
curl http://localhost:8080/actuator/health
```

## Key Architecture Decisions (ADRs)

All 15 ADRs are approved and documented in [documentation/decisions/adrs/](documentation/decisions/adrs/):

| ADR | Decision |
|-----|----------|
| DEC-001 | Single MySQL with separate schemas per microservice |
| DEC-002 | Hybrid saga: orchestration for transfers, choreography for notifications |
| DEC-003 | KYC operations integrated into User Service |
| DEC-004 | Hybrid case assignment: auto-assign with manager override |
| DEC-005 | SoD enforcement in User Service + Gateway |
| DEC-006 | JWT claims include permissions (15min expiry) |
| DEC-007 | Separate Ledger Service microservice |
| DEC-008 | Internal compliance with vendor abstraction |
| DEC-009 | Email OTP primary (no TOTP/Authenticator) |
| DEC-010 | ClamAV via native Windows/WSL2 |
| DEC-011 | RDS KMS storage encryption + app-level envelope encryption |
| DEC-012 | AWS Secrets Manager with IRSA |
| DEC-013 | Mandatory TLS 1.2+ for RDS |
| DEC-014 | Eureka DNS (local) / Kubernetes DNS (production) |
| DEC-015 | Internal KYC workflow with mock provider |

## Environments

| Environment | Purpose | Infrastructure |
|-------------|---------|----------------|
| **Local** | Developer inner loop | Native Windows/WSL2 (PowerShell script) or Docker Compose optional |
| **CI** | Automated testing | GitHub Actions with Testcontainers |
| **Staging** | Pre-production validation | AWS EKS, RDS, MSK, ElastiCache, S3, SES Sandbox |
| **Production** | Live traffic | AWS EKS (3 AZ), RDS Multi-AZ, MSK (3 AZ), ElastiCache, S3, SES Production |

## Security

- **Zero Trust**: JWT authentication, RBAC + ABAC, least privilege
- **Encryption**: MySQL KMS storage encryption + app-level envelope encryption for PII
- **Secrets**: AWS Secrets Manager with IRSA (prod); `.env` (local); webhook HMAC secrets in `.env`
- **Malware Scanning**: ClamAV via native Windows/WSL2
- **Audit**: Immutable hash-chained audit logs for all financial/KYC events
- **MFA**: Email OTP-based only (no TOTP/authenticator apps)

## Compliance

- PCI-DSS SAQ-A eligible
- SOX audit trail (immutable, hash-chained)
- RBI KYC/AML guidelines
- GDPR/PDPB data protection

## Documentation Structure

```
documentation/
├── architecture/architecture.md     # Authoritative architecture (updated 2.0)
├── architecture/diagrams/            # 17+ Mermaid diagrams
├── environments/
│   ├── local-development.md          # Native Windows/WSL2 setup (v2.0)
│   ├── environment-architecture.md   # Environment architecture
│   └── production-deployment.md      # AWS production
├── engineering/
│   ├── configuration-management.md   # Config Server architecture (v2.0)
│   ├── cicd-strategy.md              # CI/CD processes
│   └── testing-strategy.md           # Testing approach
├── security/
│   ├── rbac.md                       # RBAC specification (updated)
│   ├── audit.md                      # Security audit findings
│   └── environment-security.md       # Environment security
├── business-workflows/
│   └── kyc-workflow.md               # Maker-checker workflow
├── decisions/
│   ├── adr-register.md               # ADR register
│   └── adrs/                         # Individual ADRs
└── api/
    └── documentation.md               # API reference

postman/
├── CitiCore-API.postman_collection.json   # Main API collection
├── CitiCore-Webhook.postman_collection.json  # Webhook collection
├── CitiCore-Local.postman_environment.json     # Local environment
├── CitiCore-Webhook-Local.postman_environment.json  # Webhook environment
└── README.md                              # Postman collection guide

.env                         # Local environment variables (gitignored)
Start-CitiCoreInfra.ps1       # PowerShell infrastructure startup script
CitiCoreWebhookProxy.py       # Reverse proxy for webhook testing
docker-compose.yml            # Alternative infrastructure setup
```

## Getting Started

1. Read the [Local Development Guide](documentation/environments/local-development.md)
2. Review the [Architecture](documentation/architecture/architecture.md)
3. Check the [Implementation Roadmap](implementation/roadmap.md)
4. Review [Security & RBAC](documentation/security/rbac.md)

## Contributing

1. Fork the repository
2. Create a feature branch (`feature/JIRA-123-description`)
3. Make changes with tests
4. Submit PR with conventional commits
5. Pass all CI quality gates

## License

Internal - Confidential. CitiCore Banking Platform.