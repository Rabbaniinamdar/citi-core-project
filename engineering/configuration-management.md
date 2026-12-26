# CitiCore Banking Platform - Configuration Management Architecture

## Document Information

| Field | Value |
|-------|-------|
| **Document Title** | CitiCore Configuration Management Architecture |
| **Version** | 2.1 |
| **Status** | Approved and Synchronized |
| **Classification** | Internal - Confidential |
| **Author** | Architecture Team |
| **Reviewers** | Engineering Lead, DevOps Lead, Platform Team |
| **Last Updated** | 2026-12-14 |
| **Last Verified Against** | Repository code (all microservices, controllers, configs) |

---

## 1. Overview

This document defines the comprehensive configuration management architecture for the CitiCore Banking Platform across all environments (Local, CI, Staging, Production), with specific note that **local development uses native Windows/WSL2 infrastructure — no Docker required**.

### 1.1 Objectives

| Objective | Description |
|-----------|-------------|
| **Environment Parity** | Same application code behaves consistently across environments |
| **Zero Hardcoded Values** | No environment-specific values in source code |
| **Secure Secrets** | Zero secrets in source code, images, or Git history |
| **Runtime Flexibility** | Configuration changes without rebuild/restart where possible (via Spring Cloud Bus) |
| **Auditability** | Full traceability of configuration changes |
| **Developer Experience** | Simple native local setup; powerful production capabilities |
| **No Docker Dependency** | Local development runs natively on Windows/WSL2; Docker Compose is optional alternative |

### 1.2 Configuration Principles

| Principle | Implementation |
|-----------|----------------|
| **Explicit over Implicit** | All configuration declared; no magic defaults |
| **Profile-Based** | Spring profiles drive environment selection |
| **Externalized** | Config external to application artifacts |
| **Hierarchical** | Base → Profile → Environment → Secrets |
| **Validated** | Schema validation at startup |
| **Observable** | Configuration changes logged and audited |

---

## 2. Configuration Architecture

### 2.1 Configuration Hierarchy (Updated for Native Local)

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'primaryColor': '#1e3a8a', 'fontSize': '10px'}}}%%
graph TB
    subgraph HIERARCHY ["Configuration Resolution Hierarchy (Highest Priority Wins)"]
        SECRETS[Secrets Manager / .env.local<br/>Priority: HIGHEST<br/>(local only)]
        ENV_VARS[Environment Variables<br/>from .env.local / K8s / Docker]
        PROFILE[Profile-specific YAML<br/>application-{profile}.yml]
        BASE[application.yml<br/>Common defaults<br/>(in jar)]
        DEFAULTS[Spring Boot Defaults<br/>Priority: LOWEST]
    end
    
    DEFAULTS --> BASE
    BASE --> PROFILE
    PROFILE --> ENV_VARS
    ENV_VARS --> SECRETS
    
    note Local: .env.local contains CONFIG_WEBHOOK_SECRET, DB creds, JWT_SECRET, etc.
    note No Docker: All services run natively on Windows/WSL2
```

### 2.2 Configuration Sources by Environment

| Source | Native Local (No Docker) | Docker Compose | CI/Test | Staging | Production |
|--------|-------------------------|----------------|---------|---------|------------|
| **Base Config** | `application.yml` (jar) | `application.yml` (jar) | `application.yml` (jar) | Config Server (Git) | Config Server (Git) |
| **Profile Config** | `application-local.yml` (native) | `application-local.yml` (Docker) | `application-test.yml` | Config Server (Git) | Config Server (Git) |
| **Environment Variables** | `.env.local` + native | Docker Compose secrets | GitHub Actions Secrets | K8s EnvFrom (Secrets Manager) | K8s EnvFrom (Secrets Manager) |
| **Docker/K8s Secrets** | ❌ (native) | Docker Compose + K8s | N/A | ✅ (via ESO) | ✅ (via ESO) |
| **Spring Cloud Config** | Native (local files) | Native (Docker compose) | Native (test files) | Git Backend (staging branch) | Git Backend (main branch) |
| **Secrets Manager** | ❌ | ❌ | ❌ | ✅ (via ESO) | ✅ (via ESO) |

### 2.3 Native Local Configuration Resolution

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'primaryColor': '#1e3a8a', 'fontSize': '10px'}}}%%
graph TB
    subgraph HIERARCHY ["Configuration Resolution Hierarchy (Highest Priority Wins)"]
        SECRETS[Secrets Manager / .env.local<br/>Priority: HIGHEST<br/>(local only)]
        ENV_VARS[Environment Variables<br/>from .env.local]
        PROFILE[Profile-specific YAML<br/>application-local.yml]
        BASE[application.yml<br/>Common defaults<br/>(in jar)]
        DEFAULTS[Spring Boot Defaults<br/>Priority: LOWEST]
    end
    
    DEFAULTS --> BASE
    BASE --> PROFILE
    PROFILE --> ENV_VARS
    ENV_VARS --> SECRETS
    
    note Local: .env.local contains CONFIG_WEBHOOK_SECRET, DB creds, JWT_SECRET, etc.
    note No Docker: All services run natively on Windows/WSL2
```

### 2.4 Spring Profiles Strategy (Updated)

#### 2.4.1 Profile Definitions

| Profile | Purpose | Activated By |
|---------|---------|--------------|
| **local** | Developer laptop (native Windows/WSL2, no Docker) | `SPRING_PROFILES_ACTIVE=local,git` |
| **test** | CI integration tests (Testcontainers) | `SPRING_PROFILES_ACTIVE=test` |
| **staging** | AWS Staging environment | `SPRING_PROFILES_ACTIVE=staging` |
| **prod** | AWS Production environment | `SPRING_PROFILES_ACTIVE=prod` |

#### 2.4.2 Profile Activation

```yaml
# Docker Compose (local)
environment:
  - SPRING_PROFILES_ACTIVE=local

# Kubernetes (staging/prod)
env:
  - name: SPRING_PROFILES_ACTIVE
    valueFrom:
      configMapKeyRef:
        name: citicore-config
        key: spring.profile
```

#### 2.4.3 Profile-Specific Configuration Files

```
src/main/resources/
├── application.yml                 # Base configuration (all environments)
├── application-local.yml           # Local overrides (native)
├── application-test.yml            # CI/Testcontainers overrides
├── application-staging.yml         # Staging-specific (loaded from Config Server)
└── application-prod.yml            # Production-specific (loaded from Config Server)
```

### 2.5 Configuration Files Resolution (Updated)

The following configuration files are resolved in the specified order of precedence (highest to lowest):

| File | Purpose | Where Present | How Resolved |
|------|---------|---------------|--------------|
| **`application.yml`** | Base configuration shared across all environments | All services (in jar) | Loaded first; contains defaults for JPA, Kafka, Redis, Management, JWT |
| **`application-local.yml`** | Local development overrides (native Windows/WSL2) | All services with `SPRING_PROFILES_ACTIVE=local` | Loaded when `local` profile active; contains MySQL, Redis, MinIO, Mailpit, Eureka, Kafka local endpoints |
| **`{service}.yml`** | Service-specific base config | Config Server Git repo / native files | Loaded from Config Server; contains service-specific defaults |
| **`{service}-local.yml`** | Service-specific local overrides | Per-service resources | Loaded when `local` profile active; overrides service-specific settings |
| **`{service}-prod.yml`** | Service-specific production config | Config Server Git repo | Loaded from Config Server (Git backend); production-specific settings |
| **`application-prod.yml`** | Production-specific overrides | Config Server (Git) | Loaded when `prod` profile active via Config Server |
| **`.env.local`** | Environment variables with secrets | Manual creation by developer | Contains `CONFIG_WEBHOOK_SECRET`, `JWT_SECRET`, `DB_USERNAME`, `DB_PASSWORD`, etc. |
| **Spring Boot Defaults** | Built-in defaults in spring-boot-autoconfigure | Always active | Lowest priority; fills any gaps |

**Environment Variable Placeholders** (contain credentials, secrets, and environment-dependent connectivity values):

| Variable | Description | Source |
|----------|-------------|--------|
| `CONFIG_WEBHOOK_SECRET` | GitHub webhook HMAC-SHA256 secret | `.env.local` (local); AWS Secrets Manager (prod) |
| `JWT_SECRET` | JWT signing key (32+ chars minimum) | `.env.local` (local); AWS Secrets Manager (prod) |
| `DB_USERNAME` | Database username | `.env.local` (local); AWS Secrets Manager (prod) |
| `DB_PASSWORD` | Database password | `.env.local` (local); AWS Secrets Manager (prod) |
| `MYSQL_HOST` | MySQL host address | `.env.local` (local) |
| `MYSQL_PORT` | MySQL port | `.env.local` (local), defaults to 3306 |
| `REDIS_HOST` | Redis host address | `.env.local` (local) |
| `REDIS_PORT` | Redis port | `.env.local` (local), defaults to 6379 |
| `MINIO_ENDPOINT` | MinIO API endpoint | `.env.local` (local) |
| `MINIO_ROOT_USER` | MinIO root user | `.env.local` (local) |
| `MINIO_ROOT_PASSWORD` | MinIO root password | `.env.local` (local) |
| `EUREKA_SERVER_URL` | Eureka Server URL | `.env.local` (local), defaults to `http://localhost:8761/eureka` |
| `KAFKA_BOOTSTRAP_SERVERS` | Kafka bootstrap servers | `.env.local` (local), defaults to `localhost:9092` |
| `MAIL_HOST` | SMTP host | `.env.local` (local), defaults to `localhost` |
| `MAIL_PORT` | SMTP port | `.env.local` (local), defaults to 1025 |
| `CONFIG_SERVER_URL` | Config Server URL | `.env.local` (local), defaults to `http://localhost:8888` |
| `CONFIG_WEBHOOK_REPOSITORY` | Expected GitHub repository name | `.env.local` (local), format: `owner/repo` |
| `CONFIG_WEBHOOK_BRANCH` | Expected branch for config changes | `.env.local` (local), defaults to `main` |

### 2.6 Configuration Categories (Updated)

| Category | Description | Examples | Sensitivity | Storage |
|----------|-------------|----------|-------------|---------|
| **Application Defaults** | Base config shared across all envs | Timeouts, pool sizes, defaults | Low | `application.yml` (jar) |
| **Environment Config** | Environment-specific endpoints, flags | Kafka brokers, DB hosts, feature flags | Low | Profile YAML / Config Server |
| **Secrets** | Credentials, keys, tokens | DB passwords, JWT secret, API keys | Critical | `.env.local` (local); Secrets Manager (prod) |
| **Feature Flags** | Toggle features per environment | KYC mock provider, dual balance | Low | Profile YAML / Config Server |
| **External Integrations** | Third-party service config | KYC provider, email provider, OCR | Medium | Profile YAML + Secrets |
| **Resource Limits** | Container resource requests | CPU, memory, heap size | Low | Helm values / K8s resources |

### 2.7 Detailed Category Definitions

#### 2.7.1 Application Defaults (`application.yml`)

```yaml
# Base configuration - shared across ALL environments
server:
  port: 8080
  shutdown: graceful
  servlet:
    context-path: /api/v1

spring:
  jackson:
    serialization:
      write-dates-as-timestamps: false
    default-property-inclusion: non_null
  jpa:
    hibernate:
      ddl-auto: validate
    show-sql: false
    open-in-view: false
    properties:
      hibernate:
        format_sql: false
        jdbc:
          time_zone: UTC

# Default pool settings (can be overridden)
spring:
  datasource:
    hikari:
      maximum-pool-size: 20
      minimum-idle: 5
      connection-timeout: 30000
      idle-timeout: 600000
      max-lifetime: 1800000
      connection-test-query: SELECT 1

# Kafka defaults
spring:
  kafka:
    producer:
      key-serializer: org.apache.kafka.common.serialization.StringSerializer
      value-serializer: org.apache.kafka.common.serialization.StringSerializer
      acks: all
      retries: 3
      properties:
        delivery.timeout.ms: 30000
    consumer:
      key-deserializer: org.apache.kafka.common.serialization.StringDeserializer
      value-deserializer: org.apache.kafka.common.serialization.StringDeserializer
      group-id: ${spring.application.name}
      auto-offset-reset: earliest
      enable-auto-commit: false
      isolation-level: read_committed
      properties:
        max.poll.interval.ms: 300000
        session.timeout.ms: 45000
        heartbeat.interval.ms: 15000
        max.poll.records: 100
        request.timeout.ms: 10000
        default.api.timeout.ms: 60000

# Redis defaults
spring:
  data:
    redis:
      timeout: 2000ms
      lettuce:
        pool:
          max-active: 20
          max-idle: 10
          min-idle: 5

# Observability
management:
  endpoints:
    web:
      exposure:
        include: health,info,metrics,prometheus,refresh
  endpoint:
    health:
      probes:
        enabled: true
  metrics:
    export:
      prometheus:
        enabled: true
  tracing:
    sampling:
      probability: 0.1
```

#### 2.7.2 Environment-Specific Configuration

```yaml
# application-local.yml
spring:
  profiles:
    active: local
  cloud:
    kubernetes:
      discovery:
        enabled: false
  eureka:
    client:
      service-url:
        defaultZone: http://eureka-server:8761/eureka
      register-with-eureka: true
      fetch-registry: true
    instance:
      prefer-ip-address: true

spring:
  kafka:
    bootstrap-servers: kafka:9092
    security:
      protocol: PLAINTEXT
  datasource:
    url: jdbc:mysql://mysql:3306/${spring.application.name}?useSSL=false&allowPublicKeyRetrieval=true
  data:
    redis:
      host: redis
      port: 6379
      ssl:
        enabled: false

aws:
  s3:
    endpoint: http://minio:9000
    region: us-east-1
    path-style-access: true

spring:
  mail:
    host: mailpit
    port: 1025
    username: test
    password: test
    properties:
      mail:
        smtp:
          auth: false
          starttls:
            enable: false

kyc:
  provider: mock
  mock:
    default-verdict: VERIFIED

scanner:
  type: clamav
  clamav:
    host: clamav
    port: 3310

discovery:
  type: eureka
  eureka:
    client:
      service-url:
        defaultZone: http://eureka-server:8761/eureka
```

```yaml
# application-prod.yml
spring:
  profiles:
    active: prod
  cloud:
    config:
      server:
        git:
          uri: https://github.com/org/citicore-config
          default-label: main
          search-paths: '{application}'
          username: ${GIT_CONFIG_USER}
          password: ${GIT_CONFIG_TOKEN}
          clone-on-start: true
          force-pull: true
  kubernetes:
    discovery:
      enabled: true
  aws:
    secretsmanager:
      enabled: true
      region: us-east-1
      prefix: /citicore/${spring.profiles.active}
      profile-separator: _
      default-context: application
      name: ${spring.application.name}

features:
  kyc:
    mock-provider: false
    dual-balance: true
    document-ocr: true
    face-match: true
  account:
    dual-balance: true
    interest-accrual: true
    pdf-statements: true
  transaction:
    beneficiary-management: true
    scheduled-transfers: true
  security:
    mfa-enabled: true
    account-lockout: true
    password-policy: true
```

#### 2.7.3 Feature Flags

```yaml
# application-local.yml
features:
  kyc:
    mock-provider: true
    dual-balance: true
    document-ocr: false
    face-match: false
  account:
    dual-balance: true
    interest-accrual: false
    pdf-statements: false
  transaction:
    beneficiary-management: false
    scheduled-transfers: false
  security:
    mfa-enabled: true
    account-lockout: true
    password-policy: true
```

```yaml
# application-prod.yml
features:
  kyc:
    mock-provider: false
    dual-balance: true
    document-ocr: true
    face-match: true
  account:
    dual-balance: true
    interest-accrual: true
    pdf-statements: true
  transaction:
    beneficiary-management: true
    scheduled-transfers: true
  security:
    mfa-enabled: true
    account-lockout: true
    password-policy: true
```

### 2.8 Secrets Management (Updated)

#### 2.8.1 Secrets Architecture

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'primaryColor': '#1e3a8a', 'fontSize': '10px'}}}%%
graph TB
    subgraph SECRETS_FLOW ["Secrets Resolution Flow"]
        START[Application Startup]
        PROFILE[Detect Profile]
        
        PROFILE -->|local| LOCAL[.env.local + Native]
        PROFILE -->|test| TEST[GitHub Actions Secrets]
        PROFILE -->|staging| STAGING[AWS Secrets Manager + IRSA]
        PROFILE -->|prod| PROD[AWS Secrets Manager + IRSA]
        
        LOCAL --> SPRING[Spring Environment]
        TEST --> SPRING
        STAGING --> SPRING
        PROD --> SPRING
        
        SPRING --> VAULT[Spring Config System]
        VAULT --> BEANS[Injected into Beans]
    end
```

#### 2.8.2 Secrets Mapping

| Secret | Local | Test | Staging | Production |
|--------|-------|------|---------|------------|
| **DB Credentials** | `.env.local` | GitHub Secrets | Secrets Manager | Secrets Manager |
| **JWT Secret** | `.env.local` | GitHub Secrets | Secrets Manager | Secrets Manager |
| **S3 Credentials** | `.env.local` | GitHub Secrets | Secrets Manager | Secrets Manager |
| **Redis Credentials** | `.env.local` | GitHub Secrets | Secrets Manager | Secrets Manager |
| **Kafka SASL** | N/A | N/A | Secrets Manager | Secrets Manager |
| **SendGrid API Key** | `.env.local` | GitHub Secrets | Secrets Manager | Secrets Manager |
| **Google Vision** | `.env.local` | GitHub Secrets | Secrets Manager | Secrets Manager |
| **ClamAV** | N/A | N/A | Secrets Manager | Secrets Manager |

#### 2.8.3 Spring Cloud AWS Secrets Manager Integration

```yaml
# bootstrap.yml (or application.yml with spring.config.import)
spring:
  config:
    import: "aws-secretsmanager:"
  cloud:
    aws:
      secretsmanager:
        enabled: true
        region: ${AWS_REGION:us-east-1}
        prefix: /citicore/${spring.profiles.active}
        profile-separator: _
        default-context: application
        name: ${spring.application.name}
```

#### 2.8.4 External Secrets Operator (K8s)

```yaml
# ExternalSecret for auth-service
apiVersion: external-secrets.io/v1beta1
kind: ExternalSecret
metadata:
  name: auth-service-secrets
  namespace: citicore-prod
spec:
  refreshInterval: 1h
  secretStoreRef:
    name: aws-secrets-manager
    kind: ClusterSecretStore
  target:
    name: auth-service-secrets
    creationPolicy: Owner
  data:
    - secretKey: db-username
      remoteRef:
        key: citicore/prod/auth/db-credentials
        property: username
    - secretKey: db-password
      remoteRef:
        key: citicore/prod/auth/db-credentials
        property: password
    - secretKey: jwt-secret
      remoteRef:
        key: citicore/prod/auth/jwt-secret
    - secretKey: mail-username
      remoteRef:
        key: citicore/prod/auth/mail-credentials
        property: username
    - secretKey: mail-password
      remoteRef:
        key: citicore/prod/auth/mail-credentials
        property: password
```

#### 2.8.5 ClusterSecretStore

```yaml
apiVersion: external-secrets.io/v1beta1
kind: ClusterSecretStore
metadata:
  name: aws-secrets-manager
spec:
  provider:
    aws:
      service: SecretsManager
      region: us-east-1
      auth:
        jwt:
          serviceAccountRef:
            name: external-secrets
            namespace: external-secrets
```

### 2.9 External Service Abstractions (Same as before)

### 2.10 Feature Flags (Same as before, updated profile selections)

### 2.11 Configuration Validation (Updated)

#### 2.11.1 Startup Validation

```java
@Component
public class ConfigurationValidator implements ApplicationRunner {
    
    @Value("${spring.datasource.url}")
    private String datasourceUrl;
    
    @Value("${spring.kafka.bootstrap-servers}")
    private String kafkaBrokers;
    
    @Value("${jwt.secret}")
    private String jwtSecret;
    
    @Override
    public void run(ApplicationArguments args) {
        validateRequiredProperties();
        validateJwtSecret();
        validateDatabaseConnection();
        validateKafkaConnection();
    }
    
    private void validateRequiredProperties() {
        List<String> required = List.of(
            "spring.datasource.url",
            "spring.kafka.bootstrap-servers",
            "jwt.secret",
            "spring.data.redis.host"
        );
        
        for (String prop : required) {
            if (environment.getProperty(prop) == null) {
                throw new IllegalStateException("Required property missing: " + prop);
            }
        }
    }
    
    private void validateJwtSecret() {
        if (jwtSecret == null || jwtSecret.length() < 32) {
            throw new IllegalStateException("JWT_SECRET must be at least 32 characters");
        }
        if (jwtSecret.equals("CHANGE_ME_IN_PRODUCTION_MIN_32_CHARS")) {
            throw new IllegalStateException("JWT_SECRET is using default value!");
        }
    }
}
```

#### 2.11.2 Configuration Schema Validation

```json
{
  "groups": [
    {
      "name": "storage",
      "type": "com.citicore.config.StorageConfig",
      "sourceType": "java"
    },
    {
      "name": "features",
      "type": "com.criticcore.config.FeatureFlags",
      "sourceType": "java"
    }
  ],
  "properties": [
    {
      "name": "storage.type",
      "type": "java.lang.String",
      "description": "Storage backend type (minio, s3)",
      "defaultValue": "minio"
    },
    {
      "name": "features.kyc.mock-provider",
      "type": "java.lang.Boolean",
      "description": "Enable mock KYC provider",
      "defaultValue": true
    }
  ]
}
```

### 2.12 Deployment-Time Configuration (Updated)

#### 2.12.1 Helm Values Structure

```yaml
# helm/citicore/values-prod.yaml
global:
  imageRegistry: ghcr.io
  imageTag: v1.2.3
  imagePullSecrets: [ghcr-credentials]

# Common configuration
config:
  spring:
    profiles:
      active: prod
    datasource:
      hikari:
        maximum-pool-size: 30
    kafka:
      bootstrap-servers: ${KAFKA_BOOTSTRAP_SERVERS}
      security:
        protocol: SASL_SSL
        properties:
          sasl:
            mechanism: AWS_MSK_IAM
    data:
      redis:
        ssl:
          enabled: true
    cloud:
      kubernetes:
        discovery:
          enabled: true
      loadbalancer:
        kubernetes:
          enabled: true

# Service-specific overrides
auth-service:
  replicaCount: 3
  resources:
    limits:
      memory: 1Gi
      cpu: 1000m
    requests:
      memory: 512Mi
      cpu: 500m
  env:
    - name: SPRING_PROFILES_ACTIVE
      value: "prod"
    - name: SPRING_CONFIG_IMPORT
      value: "aws-secretsmanager:"

account-service:
  replicaCount: 5
  resources:
    limits:
      memory: 2Gi
      cpu: 2000m
  env:
    - name: SPRING_PROFILES_ACTIVE
      value: "prod"
```

### 2.13 Runtime Configuration Updates (Updated)

#### 2.13.1 Spring Cloud Bus Refresh

```bash
# Trigger refresh for all services via Config Server
curl -X POST http://config-server:8888/actuator/busrefresh

# Or target specific service
curl -X POST http://auth-service:8081/actuator/refresh
```

#### 2.13.2 @RefreshScope Beans

```java
@Component
@RefreshScope
@ConfigurationProperties(prefix = "features")
public class FeatureFlags {
    // Automatically refreshed on /actuator/refresh
    private boolean mockProvider = true;
    // ...
}
```

#### 2.13.3 External Secrets Operator Sync

```yaml
# ExternalSecret automatically syncs from Secrets Manager
# Refresh interval configurable
spec:
  refreshInterval: 1h  # Sync every hour

# Force immediate sync
kubectl annotate externalsecret auth-service-secrets \
  force-sync=now --overwrite
```

### 2.14 Configuration Drift Detection (Updated)

### 2.15 Migration Strategy (Updated)

#### 2.15.1 From Current to Target State

| Phase | Action | Timeline |
|-------|--------|----------|
| **Phase 1** | Add Spring Cloud Config Server (native) | Sprint 1 |
| **Phase 2** | Migrate local config to profiles | Sprint 1 |
| **Phase 3** | Implement profile-specific YAML files | Sprint 1 |
| **Phase 4** | Add Config Server Git backend for staging | Sprint 2 |
| **Phase 5** | Implement AWS Secrets Manager + IRSA | Sprint 2 |
| **Phase 6** | Deploy External Secrets Operator | Sprint 2 |
| **Phase 7** | Migrate staging to Git-backed Config Server | Sprint 3 |
| **Phase 8** | Migrate production to Git-backed Config Server | Sprint 3 |
| **Phase 9** | Enable Spring Cloud Bus for config refresh | Sprint 4 |
| **Phase 10** | Implement drift detection | Sprint 4 |

#### 2.15.2 Backward Compatibility

- **Config Server**: Supports both native and Git backends simultaneously
- **Profiles**: New profiles additive; existing `local` profile unchanged
- **Secrets**: `.env.local` continues to work; AWS Secrets Manager additive
- **Abstractions**: Interface-based; implementations swappable without code changes

---

## 3. Configuration File Detail

### 3.1 `application.yml` (Shared)

Resolved as the base configuration for all environments. Contains common defaults for JPA, Kafka, Redis, Management, and JWT configuration. See section 2.7.1 for full content.

### 3.2 `application-local.yml` (Native Local Overrides)

Resolved when `SPRING_PROFILES_ACTIVE=local`. Contains native Windows/WSL2 infrastructure configuration: MySQL on port 3306, Kafka on 9092, Redis on 6379, MinIO on 9000/9001, ClamAV on 3310, Mailpit on 1025/8025, Eureka on 8761. See section 2.7.2 for full content.

### 3.3 `{service}-local.yml` (Per-Service Local Overrides)

Per-service local overrides applied when `local` profile is active. Each microservice may have its own `{service}-local.yml` in `src/main/resources/`. These override service-specific settings while the shared `application-local.yml` provides the infrastructure configuration.

### 3.4 `{service}-prod.yml` (Per-Service Production Config)

Per-service production configuration loaded from Config Server Git backend. Contains production-specific settings for each microservice.

### 3.5 `application-prod.yml` (Production Overrides)

Loaded from Config Server when `SPRING_PROFILES_ACTIVE=prod`. Contains production-specific feature flags, security settings, and external service configurations.

### 3.6 `.env.local` (Local Environment Variables)

Manual creation required by developer. Contains:

```
# Config Server
CONFIG_SERVER_URL=http://localhost:8888
CONFIG_WEBHOOK_SECRET=your-256-bit-hmac-secret-here

# Database
MYSQL_HOST=localhost
MYSQL_PORT=3306
DB_USERNAME=root
DB_PASSWORD=root

# Kafka
KAFKA_BOOTSTRAP_SERVERS=localhost:9092

# Redis
REDIS_HOST=localhost
REDIS_PORT=6379

# MinIO
MINIO_ENDPOINT=http://localhost:9000
MINIO_ROOT_USER=minioadmin
MINIO_ROOT_PASSWORD=minioadmin123

# Eureka
EUREKA_SERVER_URL=http://localhost:8761/eureka

# Mail
MAIL_HOST=localhost
MAIL_PORT=1025
MAIL_USERNAME=test
MAIL_PASSWORD=test

# JWT
JWT_SECRET=local-dev-secret-minimum-32-characters-long-for-hs256

# Application
SPRING_PROFILES_ACTIVE=local
```

**Important**: `.env.local` is gitignored and must never be committed. It contains all credentials, secrets, and environment-dependent connectivity values.

### 3.7 `config-server/src/main/resources/application-native.yml`

Config Server native profile configuration. Uses filesystem-based configuration search at `file:///citicore-config`. Enables Spring Cloud Bus with byte-array Kafka serialization for config events. See the actual file in the repository for full content.

### 3.8 `config-server/src/main/resources/application-git.yml`

Config Server Git profile configuration. Uses Git backend for configuration retrieval. Requires `CONFIG_GIT_URI`, `CONFIG_GIT_USERNAME`, `CONFIG_GIT_TOKEN` environment variables. See the actual file in the repository for full content.

### 3.9 `citicore-config/application.yml` (Configuration Repository)

Shared configuration repository used by Config Server native profile. Contains base configuration: Eureka discovery, JPA/Hibernate, MVC, Jackson, Lifecycle, Kafka, Redis, DataSource, Management, and JWT settings. See the actual file in the repository for full content.

### 3.10 `citicore-config/application-local.yml` (Local Config Repository Overrides)

Shared local overrides for the configuration repository. Contains datasource, JPA, Kafka, Redis, Mail, AWS S3, Eureka, management, and JWT configuration for local development. See the actual file in the repository for full content.

---

## 4. Configuration Precedence Summary

**Final precedence (highest wins):**

1. **`.env.local` environment variables** (local only) - Contains secrets, DB creds, JWT secret, webhook secret
2. **Profile-specific YAML** (`application-local.yml`, `{service}-local.yml`, `application-prod.yml`, etc.)
3. **Base `application.yml`** (in jar) - Common defaults
4. **Spring Boot Defaults** - Lowest priority

**Native Local Resolution Order:**

```
.env.local env vars → application-local.yml → application.yml (in jar) → Spring Boot defaults
```

**Production (Config Server Git) Resolution Order:**

```
Git repository → application-prod.yml → application.yml (in jar) → Spring Boot defaults
```

**Environment Variable Placeholders** contain credentials, secrets, and environment-dependent connectivity values according to the existing architecture. Do not move unrelated business configuration into environment variables.

---

## 5. Configuration Refresh Mechanisms (Updated)

### 5.1 Spring Cloud Bus Kafka Refresh

The platform uses **Spring Cloud Bus** with **Kafka** to broadcast configuration refresh events. This is the primary mechanism for runtime configuration updates without service restart.

**Flow:**

1. Developer pushes configuration change to Git repository (or updates native files)
2. Config Server detects change (webhook / polling)
3. Config Server publishes `RefreshRemoteApplicationEvent` to Kafka topic `${\spring.cloud.bus.destination:refresh}`
4. All services subscribed to the bus destination receive the event
5. `@RefreshScope` beans reinitialize with new configuration
6. Services read updated configuration from Config Server on next request

**Important**: Publishing arbitrary JSON to Kafka is **NOT** equivalent to publishing a native Spring Cloud Bus refresh event. The platform must use `RefreshRemoteApplicationEvent` with the correct destination and origin service identifier. Kafka carries the refresh notification, while the microservice retrieves updated configuration from Config Server.

### 5.2 Refresh Remote Application Event

```java
// Published by Config Monitor Controller
RefreshRemoteApplicationEvent event = new RefreshRemoteApplicationEvent(
    this,
    busProperties.getId(),
    busProperties.getDestination()
);
eventPublisher.publishEvent(event);
```

### 5.3 Targeted Service Refresh

```java
// Refresh specific service
RefreshRemoteApplicationEvent event = new RefreshRemoteApplicationEvent(
    this,
    busProperties.getId(),
    "auth-service"  // destination service ID
);
eventPublisher.publishEvent(event);
```

### 5.4 Shared Configuration Refresh

When configuration files change that are not service-specific (e.g., `application.yml`, shared feature flags), a **global refresh** is published that refreshes all services.

### 5.5 Configuration Refresh Limitations

- Only `@RefreshScope` beans are automatically reinitialized
- Services must read updated configuration from Config Server on next request
- Kafka serialization uses **ByteArraySerializer/Deserializer** for config events (different from business event StringSerializer)
- Changes to `application.yml` require Config Server restart or bus refresh
- Webhook-triggered refresh only works for push events to configured repository/branch

### 5.6 Webhook-Driven Configuration Refresh

The GitHub webhook integration (see separate webhook integration documentation) triggers configuration refresh events when push events occur in the `citicore-config` repository. The flow is:

1. GitHub push event → Cloudflare Quick Tunnel → Python Reverse Proxy (port 8889) → Config Server (`/actuator/webhook`)
2. Config Monitor Controller validates HMAC signature, repository, and branch
3. Changed files are analyzed to identify affected services
4. Refresh events are published via Spring Cloud Bus to Kafka
5. Targeted services reinitialize `@RefreshScope` beans

---

## 6. Configuration File Details (Complete List)

| File | Purpose | Profile | Priority | Content |
|------|---------|---------|----------|---------|
| `application.yml` | Base configuration | All | 4 (lowest) | JPA, Kafka, Redis, Management, JWT defaults |
| `application-local.yml` | Local overrides | `local` | 1 (highest native) | MySQL, Redis, MinIO, Mail, Eureka, Kafka local config |
| `application-test.yml` | Test overrides | `test` | 2 | Testcontainers config |
| `application-staging.yml` | Staging overrides | `staging` | 3 (from Config Server Git) | Staging-specific settings |
| `application-prod.yml` | Production overrides | `prod` | 3 (from Config Server Git) | Production-specific settings |
| `{service}.yml` | Service base config | Config Server | varies | Service-specific defaults from Git repo |
| `{service}-local.yml` | Service local overrides | `local` + per-service | 1 (highest, per-service) | Service-specific local overrides |
| `{service}-prod.yml` | Service production config | `prod` + per-service | 3 (from Config Server Git) | Service-specific production config |
| `.env.local` | Environment variables (secrets) | Local only | 1 (highest, secrets) | `CONFIG_WEBHOOK_SECRET`, `JWT_SECRET`, DB creds, etc. |
| `config-server/application-native.yml` | Config Server native | Config Server | 1 | Native search locations, Bus enabled, byte-array serializers |
| `config-server/application-git.yml` | Config Server Git | Config Server | 2 | Git URI, credentials, health settings |
| `citicore-config/application.yml` | Config repo base | Config Server native | 1 | Eureka, JPA, Kafka, Redis, Management, JWT |
| `citicore-config/application-local.yml` | Config repo local overrides | Config Server native | 2 | Datasource, Kafka, Redis, Mail, JWT local overrides |

---

## 7. Document Control

| Version | Date | Author | Changes |
|---------|------|--------|---------|
| 1.0 | 2026-11-19 | Architecture Team | Initial Configuration Management Architecture |
| 2.0 | 2026-12-10 | Architecture Team | Added native local profile support, removed Docker dependency |
| 2.1 | 2026-12-14 | Architecture Team | Synchronized with actual repository implementation, updated webhook integration, updated configuration precedence |

**END OF DOCUMENT**