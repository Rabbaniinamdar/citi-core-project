# CitiCore Docker-to-Local Connectivity Migration Plan

## Executive Summary
Migrate CitiCore microservice connectivity from Docker-specific hostnames to localhost-based connectivity for local Java application execution.

---

## 1. Connection Changes Required

| Configuration Property | Previous Docker Address | Environment Variable | Local Address | Verification |
|---|---|---|---|---|
| `eureka.client.service-url.defaultZone` | `http://eureka-server:8761/eureka` | `EUREKA_SERVER_URL` | `http://localhost:8761/eureka` | Eureka dashboard accessible |
| `spring.kafka.bootstrap-servers` | `kafka:9092` (internal) | `KAFKA_BOOTSTRAP_SERVERS` | `localhost:29092` (EXTERNAL listener) | Kafka topics listable |
| `spring.data.redis.host` | `redis` | `REDIS_HOST` | `localhost` | Redis ping successful |
| `spring.data.redis.port` | `6379` | `REDIS_PORT` | `6379` | Redis ping successful |
| `spring.mail.host` | `mailpit` | `MAIL_HOST` | `localhost` | Mailpit UI accessible |
| `spring.mail.port` | `1025` | `MAIL_PORT` | `1025` | Mailpit UI accessible |
| `aws.s3.endpoint` | `http://minio:9000` | `MINIO_ENDPOINT` | `http://localhost:9000` | MinIO console accessible |
| `spring.datasource.url` (host) | `mysql` | `MYSQL_HOST` | `localhost` | MySQL connection successful |
| `spring.datasource.url` (port) | `3306` | `MYSQL_PORT` | `3306` | MySQL connection successful |
| `spring.config.import` (Config Server) | `http://config-server:8888` | `CONFIG_SERVER_URL` | `http://localhost:8888` | Config Server accessible |
| `spring.cloud.stream.kafka.binder.brokers` | `kafka:9092` | `KAFKA_BROKERS` | `localhost:29092` | Config Server starts |

---

## 2. Environment Variables to Add/Update in .env

### New Variables (Connection Overrides)
```dotenv
# Service Discovery
EUREKA_SERVER_URL=http://localhost:8761/eureka

# Kafka - Use EXTERNAL listener for local Java apps
KAFKA_BOOTSTRAP_SERVERS=localhost:29092
KAFKA_BROKERS=localhost:29092

# Database
MYSQL_HOST=localhost
MYSQL_PORT=3306

# Redis
REDIS_HOST=localhost
REDIS_PORT=6379

# MinIO
MINIO_ENDPOINT=http://localhost:9000

# Mailpit
MAIL_HOST=localhost
MAIL_PORT=1025

# Config Server
CONFIG_SERVER_URL=http://localhost:8888
```

### Existing Variables to Fix
- Fix typo: `KAFKA_BOOTSTRAP_SERVERS=localhsot:9092` → `KAFKA_BOOTSTRAP_SERVERS=localhost:29092`
- Fix: `KAFKA_BROKERS=localhost:9092` → `KAFKA_BROKERS=localhost:29092`

### Preserve Existing (Secrets/Business Config)
- `JWT_SECRET`, `DB_USERNAME`, `DB_PASSWORD`, `MAIL_USERNAME`, `MAIL_PASSWORD`
- `AWS_*`, `MINIO_ROOT_*`, `CONFIG_GIT_*`, `S3_BUCKET`

---

## 3. Config Files to Modify in citicore-config

### application.yml (Shared)
- Line 18: Change default EUREKA defaultZone to use `${EUREKA_SERVER_URL}`
- Line 79: Already uses `${KAFKA_BOOTSTRAP_SERVERS:localhost:9092}` - update default to `localhost:29092`
- Line 119-120: Already uses `${REDIS_HOST:localhost}` and `${REDIS_PORT:6379}` ✓

### application-local.yml (Shared Local)
- Line 17: Use `${MYSQL_HOST:localhost}:${MYSQL_PORT:3306}`
- Line 35: Change to `${KAFKA_BOOTSTRAP_SERVERS:localhost:29092}`
- Line 51-52: Already localhost ✓
- Line 59-60: Change to `${MAIL_HOST:localhost}` and `${MAIL_PORT:1025}`
- Line 73: Change to `${MINIO_ENDPOINT:http://localhost:9000}`
- Line 84: Change to `${EUREKA_SERVER_URL:http://localhost:8761/eureka}`
- Line 77-78: Use `${MINIO_ROOT_USER}` and `${MINIO_ROOT_PASSWORD}`

### Service-Specific Local Files

#### auth-service-local.yml
- Line 19: Change `bootstrap-servers: localhost:9092` → `${KAFKA_BOOTSTRAP_SERVERS:localhost:29092}`

#### user-service-local.yml
- Line 13: Change `bootstrap-servers: kafka:9092` → `${KAFKA_BOOTSTRAP_SERVERS:localhost:29092}`
- Line 18: Change `endpoint: http://localhost:9000` → `${MINIO_ENDPOINT:http://localhost:9000}`

#### account-service-local.yml
- Line 19: Change `host: redis` → `${REDIS_HOST:localhost}`
- Line 20: Change `port: 6379` → `${REDIS_PORT:6379}`
- Line 25: Change `bootstrap-servers: kafka:9092` → `${KAFKA_BOOTSTRAP_SERVERS:localhost:29092}`

#### transaction-service-local.yml
- Line 13: Change `bootstrap-servers: kafka:9092` → `${KAFKA_BOOTSTRAP_SERVERS:localhost:29092}`

#### notification-service-local.yml
- Line 8: Change `host: mailpit` → `${MAIL_HOST:localhost}`
- Line 9: Change `port: 1025` → `${MAIL_PORT:1025}`
- Line 20: Change `bootstrap-servers: kafka:9092` → `${KAFKA_BOOTSTRAP_SERVERS:localhost:29092}`

#### eureka-server-local.yml
- Line 16: Already uses `http://localhost:8761/eureka` but should use `${EUREKA_SERVER_URL}`

---

## 4. Config Files to Delete (Duplicates)

### config-repo/ (DELETE - Duplicate of citicore-config)
- All files in `config-repo/` are duplicates of `citicore-config/`
- Config Server native profile points to `citicore-config`, not `config-repo`

### config-repo-local/ (DELETE - Duplicate of citicore-config)
- All files in `config-repo-local/` are duplicates of `citicore-config/*-local.yml`
- Config Server native profile points to `citicore-config`

### citicore-config/ (KEEP - Primary config repo)
- This is the authoritative configuration repository
- Mounted into Config Server container at `/citicore-config`
- Referenced by `SPRING_CLOUD_CONFIG_SERVER_NATIVE_SEARCH_LOCATIONS: file:/citicore-config`

---

## 5. Configuration Defects to Fix

### Critical
1. **Typo in .env**: `KAFKA_BOOTSTRAP_SERVERS=localhsot:9092` → `localhost:29092`
2. **Wrong Kafka port in .env**: `KAFKA_BROKERS=localhost:9092` → `localhost:29092`
3. **Config Server native path**: `file:///C:/Users/nitis/OneDrive/Desktop/CitiCoreProject/citicore-config` - Windows absolute path, should use relative or env var

### High Priority
4. **user-service-local.yml**: Uses `kafka:9092` (docker hostname) instead of localhost
5. **account-service-local.yml**: Uses `redis` (docker hostname) instead of localhost
6. **notification-service-local.yml**: Uses `mailpit` (docker hostname) instead of localhost
7. **application-local.yml**: Hardcoded MinIO credentials instead of env vars

### Medium Priority
8. **eureka-server-local.yml**: Hardcoded defaultZone instead of `${EUREKA_SERVER_URL}`
9. **config-service/application-native.yml**: Windows absolute path in search-locations

---

## 6. Verification Steps

### Pre-Migration
- [ ] Backup current configuration
- [ ] Document current working state

### Post-Migration Verification
- [ ] YAML syntax validation (all files)
- [ ] No duplicate keys in any YAML file
- [ ] All environment variable placeholders resolve
- [ ] Config Server starts with native profile
- [ ] Config Server serves configuration from citicore-config
- [ ] Eureka Server starts and registers
- [ ] All microservices start and register with Eureka
- [ ] API Gateway routes to services via lb://
- [ ] MySQL connectivity (auth, user, account, transaction DBs)
- [ ] Kafka connectivity (produce/consume on localhost:29092)
- [ ] Redis connectivity (localhost:6379)
- [ ] MinIO connectivity (localhost:9000)
- [ ] Mailpit connectivity (localhost:1025/8025)
- [ ] ClamAV connectivity (localhost:3310) - if used
- [ ] Existing tests pass

### Docker Infrastructure Still Required
- MySQL (port 3306)
- Redis (port 6379)
- Kafka (ports 9092 internal, 29092 external)
- MinIO (ports 9000, 9001)
- Mailpit (ports 1025, 8025)
- ClamAV (port 3310)

---

## 7. Files Summary

### Created
- `.env.example` (updated with all required variables)
- `.env` (updated with local values)

### Modified
- `citicore-config/application.yml`
- `citicore-config/application-local.yml`
- `citicore-config/auth-service-local.yml`
- `citicore-config/user-service-local.yml`
- `citicore-config/account-service-local.yml`
- `citicore-config/transaction-service-local.yml`
- `citicore-config/notification-service-local.yml`
- `citicore-config/eureka-server-local.yml`
- `config-service/src/main/resources/application-native.yml`
- `.env`

### Deleted
- `config-repo/` (entire directory)
- `config-repo-local/` (entire directory)

---

## 8. Risk Assessment

| Risk | Impact | Mitigation |
|---|---|---|
| Kafka advertised listeners mismatch | High | Verified EXTERNAL://localhost:29092 in docker-compose |
| Config Server path hardcoded | Medium | Use relative path or env var |
| Services fail to start | High | Test each service independently |
| Duplicate config repos cause confusion | Medium | Delete config-repo and config-repo-local |
| Environment variable loading fails | Medium | Verify Spring Boot loads .env via mechanism |

---

## 9. Rollback Plan
1. Git revert all changes
2. Restore config-repo and config-repo-local from git history
3. Restore original .env
4. Restart Docker Compose stack