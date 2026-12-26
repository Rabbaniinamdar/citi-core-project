# CitiCore Banking Platform - Local Development Guide

## Document Information

| Field | Value |
|-------|-------|
| **Document Title** | CitiCore Local Development Guide |
| **Version** | 2.0 |
| **Status** | Approved |
| **Classification** | Internal - Confidential |
| **Author** | Architecture Team |
| **Reviewers** | Engineering Lead, DevOps Lead |
| **Last Updated** | 2026-12-14 |

---

## Table of Contents

1. [Prerequisites](#1-prerequisites)
2. [Option A: Native Windows/WSL2 Setup](#2-option-a-native-windowswsl2-setup)
3. [Option B: Docker Compose Setup](#3-option-b-docker-compose-setup)
4. [Environment Configuration](#4-environment-configuration)
5. [Infrastructure Services](#5-infrastructure-services)
6. [Running Microservices](#6-running-microservices)
7. [Webhook Reverse Proxy Setup](#7-webhook-reverse-proxy-setup)
8. [Development Workflows](#8-development-workflows)
9. [Testing](#9-testing)
10. [Troubleshooting](#10-troubleshooting)
11. [Reset Procedures](#11-reset-procedures)
12. [Common Commands Reference](#12-common-commands-reference)

---

## 1. Prerequisites

### 1.1 Required Software (Native Windows/WSL2)

| Tool | Minimum Version | Installation |
|------|-----------------|--------------|
| **Java** | 17 (LTS) | `winget install --id Microsoft.OpenJDK.17` |
| **Maven** | 3.9+ | Included with IntelliJ or use `./mvnw` |
| **Git** | 2.40+ | Included with WSL2 Ubuntu |
| **PowerShell 5.1+ / 7+** | - | Pre-installed on Windows |
| **WSL2 with Ubuntu 22.04+** | - | `wsl --install` |
| **IDE** | IntelliJ IDEA 2023.3+ / VS Code 1.85+ | |
| **cloudflared** | Latest | `winget install --id Cloudflare.cloudflared` (for webhooks) |

### 1.2 Windows Prerequisites (WSL2 Ubuntu)

Run once in WSL2 terminal:
```bash
# Install Java and tools
sudo apt update && sudo apt install -y openjdk-17-jdk maven redis-server

# Install ClamAV (optional, for document scanning)
sudo apt install -y clamav clamav-daemon

# Start and enable services at boot
sudo systemctl enable redis-server clamav-daemon.socket clamav-daemon.service clamav-freshclam
```

### 1.3 System Requirements

| Resource | Minimum | Recommended |
|----------|---------|-------------|
| **RAM** | 8 GB | 16 GB+ |
| **CPU** | 4 cores | 8+ cores |
| **Disk** | 20 GB free | 50 GB+ free |
| **OS** | Windows 10/11 with WSL2 | Any |

### 1.4 Verify Installation

```bash
java -version
./mvnw -version  # or mvn -version
git --version
```

---

## 2. Option A: Native Windows/WSL2 Setup

### 2.1 Prerequisites

Install required tools:
```powershell
# Install JDK 17
winget install --id Microsoft.OpenJDK.17 --exact
```

### 2.2 Infrastructure Startup Script

Use the provided PowerShell script to start all infrastructure components:

```powershell
# Run PowerShell as Administrator
.\Start-CitiCoreInfra.ps1
```

**Parameters:**
- `-Status` - Check status of all infrastructure ports
- `-MailpitDatabase "C:\path\to\mailpit.db"` - Path to Mailpit database (required for first run)
- `-EnableFreshClam` - Enable automatic ClamAV signature updates

**What happens:**
1. Checks if each service port is already in use
2. Starts MySQL (via Windows Service)
3. Starts WSL2 keepalive process
4. Starts Redis, ClamAV via systemd in WSL2
5. Starts Kafka
6. Starts MinIO
7. Starts Mailpit
8. Starts Zipkin
9. Waits 120 seconds for endpoints to be ready
10. Reports status of all services

### 2.3 Verify Infrastructure

After the script completes, verify all ports are reachable:

```powershell
# Check infrastructure status
.\Start-CitiCoreInfra.ps1 -Status
```

Expected output:
```
MySQL [3306] - REACHABLE     (Green)
Kafka [9092] - REACHABLE      (Green)
Redis [6379] - REACHABLE      (Green)
MinIO [9000] - REACHABLE      (Green)
MinIOConsole [9001] - REACHABLE (Green)
ClamAV [3310] - REACHABLE     (Green)
MailpitSMTP [1025] - REACHABLE (Green)
MailpitUI [8025] - REACHABLE  (Green)
Zipkin [9411] - REACHABLE     (Green)
```

### 2.4 Manual Service Control

**Check service status:**
```powershell
.\Start-CitiCoreInfra.ps1 -Status
```

**Restart specific service:**
- MySQL: Windows Services → MySQL91 → Restart
- Redis: `wsl -d Ubuntu -u root -- systemctl restart redis-server`
- Kafka: Kill existing `kafka.Kafka` process, then restart via script
- MinIO: Kill `minio.exe` process, restart with credentials
- Mailpit: Kill `mailpit.exe` process, restart with database path

---

## 3. Option B: Docker Compose Setup

### 3.1 Clone Repository

```bash
git clone <repository-url>
cd CitiCoreProject
```

### 3.2 Configure Environment

```bash
# Copy example environment file
cp .env.example .env.local
# Edit .env.local with your values (at minimum: JWT_SECRET)
```

### 3.3 Start Infrastructure

```bash
# Start core infrastructure first
docker compose up -d mysql redis kafka minio clamav mailpit eureka-server config-server

# Wait for health checks (30-60 seconds)
docker compose ps

# Verify all infrastructure healthy
docker compose ps --format "table {{.Name}}\t{{.Status}}\t{{.Ports}}"
```

---

## 4. Environment Configuration

### 4.1 .env.local Structure

The `.env` file at project root contains all configuration:

```bash
# Spring Profiles
SPRING_PROFILES_ACTIVE=local,git

# Config Server
CONFIG_SERVER_URL=http://localhost:8888

# Service Discovery
EUREKA_SERVER_URL=http://localhost:8761/eureka

# Kafka
KAFKA_BOOTSTRAP_SERVERS=localhost:9092

# Database
MYSQL_HOST=localhost
DB_USERNAME=root
DB_PASSWORD=root
DB_NAME=citicore

# Redis
REDIS_HOST=localhost
REDIS_PORT=6379

# MinIO (S3-Compatible)
MINIO_ENDPOINT=http://localhost:9000
MINIO_ROOT_USER=minioadmin
MINIO_ROOT_PASSWORD=minioadmin

# JWT Security
JWT_SECRET=9f3c8a7b6d2e1f4c9a8b7c6d5e4f3a2b1c9d8e7f6a5b4c3d2e1f0a9b8c7d6e5f

# Email (Mailpit)
MAIL_HOST=localhost
MAIL_PORT=1025
MAIL_USERNAME=test
MAIL_PASSWORD=test

# Webhook Configuration
CONFIG_WEBHOOK_SECRET="VHi+XmMRyTxxDuoUQJpdCJ2fg1O1OoRXdusWe+eHoBI="
CONFIG_WEBHOOK_REPOSITORY=citicore-config
CONFIG_WEBHOOK_BRANCH=main
```

### 4.2 Profile-Specific Configuration

| Profile | Config File | Active When |
|---------|-------------|-------------|
| `local` | `application-local.yml` | Native/WSL2 or Docker |
| `native` | `application-native.yml` | Config Server native profile |
| `test` | `application-test.yml` | CI / Testcontainers |
| `staging` | `application-staging.yml` | AWS Staging |
| `prod` | `application-prod.yml` | AWS Production |

---

## 5. Infrastructure Services

### 5.1 Service Endpoints

| Service | Local Port | Purpose |
|---------|-----------|---------|
| **MySQL** | 3306 | Primary database |
| **Kafka** | 9092 | Event streaming |
| **Redis** | 6379 | Caching & sessions |
| **MinIO API** | 9000 | Object storage |
| **MinIO Console** | 9001 | S3 management UI |
| **ClamAV** | 3310 | Malware scanning |
| **Mailpit SMTP** | 1025 | Email capture |
| **Mailpit UI** | 8025 | Email viewing |
| **Zipkin** | 9411 | Distributed tracing |
| **Eureka** | 8761 | Service registry |
| **Config Server** | 8888 | Centralized config |

### 5.2 Service Dependencies

```mermaid
graph TD
    MYSQL[(MySQL)] --> AUTH
    MYSQL --> USER
    MYSQL --> ACCOUNT
    MYSQL --> TXN
    
    REDIS[(Redis)] --> ACCOUNT
    REDIS --> GATEWAY
    
    KAFKA[Kafka] --> AUTH
    KAFKA --> USER
    KAFKA --> ACCOUNT
    KAFKA --> TXN
    KAFKA --> NOTIF
    
    MINIO[(MinIO)] --> USER
    MINIO --> ACCOUNT
    
    CLAMAV[ClamAV] --> ACCOUNT
    
    MAILPIT[Mailpit] --> AUTH
    MAILPIT --> NOTIF
    
    EUREKA[Eureka] --> ALL_SERVICES[All Services]
    CONFIG[Config Server] --> ALL_SERVICES
```

### 5.3 Health Check Commands

```powershell
# Check infrastructure status (native setup)
.\Start-CitiCoreInfra.ps1 -Status

# Check specific services
Test-NetConnection -Port 3306 -ComputerName localhost  # MySQL
Test-NetConnection -Port 9092 -ComputerName localhost  # Kafka
Test-NetConnection -Port 6379 -ComputerName localhost  # Redis
```

```bash
# Docker check
docker compose ps
docker compose exec mysql mysqladmin ping -h localhost -u root -p
redis-cli ping
```

---

## 6. Running Microservices

### 6.1 Via IntelliJ IDEA (Recommended)

1. **Import Project**: File → Open → Select `pom.xml` → Open as Project
2. **Configure SDK**: File → Project Structure → SDK → Java 17
3. **Configure .env**: File → Settings → Tools → Environment Variables → Load from `.env`
4. **Create Run Configurations** for each service:

**Auth Service:**
- Main class: `com.citicore.auth.AuthApplication`
- VM options: `-Dspring.profiles.active=local -Dspring.config.import=optional:configserver:http://localhost:8888`
- Environment file: `.env`
- Working directory: `$MODULE_WORKING_DIR$`

**Common VM Options:**
```
-Dspring.profiles.active=local
-Dspring.config.import=optional:configserver:http://localhost:8888
-Deureka.client.service-url.defaultZone=http://localhost:8761/eureka
-Dspring.cloud.kubernetes.discovery.enabled=false
```

### 6.2 Via Docker Compose

```bash
# Start all services
docker compose up -d auth-service user-service account-service transaction-service notification-service api-gateway ledger-service

# View logs
docker compose logs -f auth-service
docker compose logs -f --tail=100 user-service
```

### 6.3 Service Ports

| Service | Port | Health Endpoint |
|---------|------|-----------------|
| API Gateway | 8080 | `/actuator/health` |
| Auth Service | 8081 | `/actuator/health` |
| User Service | 8082 | `/actuator/health` |
| Account Service | 8083 | `/actuator/health` |
| Transaction Service | 8084 | `/actuator/health` |
| Notification Service | 8085 | `/actuator/health` |
| Ledger Service | 8086 | `/actuator/health` |
| Config Server | 8888 | `/actuator/health` |
| Eureka Server | 8761 | — (UI at `/`)` |

---

## 7. Webhook Reverse Proxy Setup

### 7.1 Purpose

The Python reverse proxy (`CitiCoreWebhookProxy.py`) forwards GitHub webhook requests from Cloudflare Quick Tunnel to the Config Server.

### 7.2 Start Webhook Proxy

```powershell
# Prerequisite: Python 3.x installed
python CitiCoreWebhookProxy.py
```

The proxy will start on `http://127.0.0.1:8889` and forward requests to `http://127.0.0.1:8888`.

### 7.3 Cloudflare Quick Tunnel

```powershell
# Install cloudflared
winget install --id Cloudflare.cloudflared --exact

# Verify installation
cloudflared --version

# Start Quick Tunnel (forwarding local 8889 to public URL)
cloudflared tunnel --url http://127.0.0.1:8889
```

The command will output a public URL like `https://genuine-moon-<random>.trycloudflare.com`.

### 7.4 Configure GitHub Webhook

1. Go to `citicore-config` repository → Settings → Webhooks
2. Add webhook with the Cloudflare URL: `https://<url-from-cloudflared>/actuator/webhook`
3. Set Content-Type: `application/json`
4. Add webhook secret from `.env`: `CONFIG_WEBHOOK_SECRET`
5. Enable SSL verification
6. Select "Just the push event"
7. Enable the webhook

---

## 8. Development Workflows

### 8.1 Feature Branch Workflow

```bash
# 1. Create feature branch
git checkout main
git pull origin main
git checkout -b feature/JIRA-123-description

# 2. Make changes
# ... edit code ...

# 3. Run local tests
./mvnw test -pl auth-service -Dspring.profiles.active=local

# 4. Commit with conventional commits
git add .
git commit -m "feat(auth): add password validation rule"

# 5. Push and create PR
git push origin feature/JIRA-123-description
# Create PR on GitHub
```

### 8.2 Database Changes

```bash
# 1. Create Flyway migration
# File: auth-service/src/main/resources/db/migration/V5__add_login_attempts.sql

# 2. Reset database if needed (Docker)
docker compose down -v mysql
docker compose up -d mysql

# 3. Verify migrations applied
docker compose exec mysql mysql -u root -p -e "SELECT * FROM flyway_schema_history;"
```

### 8.3 Kafka Topic Management

```bash
# List topics
docker compose exec kafka /opt/kafka/bin/kafka-topics.sh --bootstrap-server localhost:9092 --list

# Create topic manually
docker compose exec kafka /opt/kafka/bin/kafka-topics.sh \
  --bootstrap-server localhost:9092 \
  --create --topic custom-topic \
  --partitions 3 --replication-factor 1

# View messages
docker compose exec kafka /opt/kafka/bin/kafka-console-consumer.sh \
  --bootstrap-server localhost:9092 \
  --topic kyc-case-topic \
  --from-beginning \
  --max-messages 10
```

---

## 9. Testing

### 9.1 Unit Tests

```bash
# Run all unit tests
./mvnw test

# Run for specific module
./mvnw test -pl auth-service

# Run with coverage
./mvnw test jacoco:report

# View coverage report
open target/site/jacoco/index.html
```

### 9.2 Integration Tests

```bash
# Run integration tests (requires infrastructure running)
./mvnw verify -Dspring.profiles.active=local
```

### 9.3 Contract Tests

```bash
# Run consumer-driven contract tests
./mvnw test -Dtest=*ContractTest
```

### 9.4 Postman/Newman Testing

```bash
# Run with Postman collections
newman run postman/CitiCore-API.postman_collection.json \
  -e postman/CitiCore-Local.postman_environment.json
```

---

## 10. Troubleshooting

### 10.1 Common Issues

| Issue | Symptoms | Resolution |
|-------|----------|------------|
| **Service won't start** | Container exits immediately or port in use | Check logs: `docker compose logs <service>` or IDE run console |
| **Database connection failed** | `Communications link failure` | Verify MySQL healthy; check `DB_USERNAME`/`DB_PASSWORD` in `.env` |
| **Kafka connection refused** | `Connection to localhost:9092 failed` | Use `localhost:9092` internally; verify port mapping |
| **Eureka registration fails** | Service not in Eureka dashboard | Check `eureka.client.service-url.defaultZone` |
| **Config Server not loading** | Properties not found | Verify `SPRING_CONFIG_IMPORT` and Config Server health |
| **Port already in use** | `BindException: Address already in use` | Change host port in overrides |
| **JWT_SECRET too short** | Authentication fails | Ensure 64-character hex string |
| **Mailpit not receiving emails** | Email tests fail | Check SMTP config matches Mailpit port (1025) |
| **ClamAV scan fails** | Connection refused | Verify ClamAV healthy: `systemctl status clamav-daemon` in WSL2 |

### 10.2 Service-Specific Issues

#### Auth Service
- JWT_SECRET must be exactly 64 hex characters
- Password reset emails require Mailpit to be running
- Register endpoint sends email OTP if email exists

#### User Service
- KYC document upload requires MinIO to be running
- KYC submission triggers case creation in user database
- Profile updates validate email uniqueness

#### Account Service
- Account creation requires KYC status = VERIFIED
- Balance queries are served from Redis cache
- Fund transfer validation requires account ownership

#### Transaction Service
- Saga orchestrated via Kafka topics
- Idempotency keys prevent duplicate transactions
- Transaction status polling required for async operations

---

## 11. Reset Procedures

### 11.1 Complete Environment Reset (Docker)

```bash
# Stop all containers and remove volumes
docker compose down -v

# Remove any orphaned networks
docker network prune -f

# Start fresh
docker compose up -d

# Verify all healthy
docker compose ps
```

### 11.2 Service-Specific Reset

```bash
# Reset single service
docker compose rm -f auth-service
docker compose up -d auth-service

# Reset database only
docker compose down -v mysql
docker compose up -d mysql

# Reset Kafka topics
docker compose down -v kafka
docker compose up -d kafka
```

### 11.3 Native Windows/WSL2 Reset

```powershell
# Stop WSL2 services
wsl -d Ubuntu -u root -- systemctl stop redis-server clamav-daemon.socket clamav-daemon.service

# Reset MinIO data
Remove-Item -Recurse -Force C:\minio\data

# Restart infrastructure
.\Start-CitiCoreInfra.ps1
```

---

## 12. Common Commands Reference

### 12.1 Docker Compose Commands

```bash
# Start/stop
docker compose up -d                    # Start all
docker compose down                     # Stop all
docker compose down -v                  # Stop + remove volumes
docker compose restart <service>        # Restart service
docker compose up -d --build <service>  # Rebuild and start

# Logs
docker compose logs -f                  # Follow all
docker compose logs -f <service>        # Follow specific
docker compose logs --tail=100 <service> # Last 100 lines

# Status
docker compose ps                       # List containers
docker compose ps --format "table {{.Name}}\t{{.Status}}\t{{.Ports}}"

# Exec
docker compose exec <service> bash      # Shell into container
docker compose exec mysql mysql -u root -p  # MySQL shell
```

### 12.2 Maven Commands

```bash
# Build
./mvnw clean install                    # Full build
./mvnw clean install -DskipTests        # Skip tests
./mvnw clean install -pl auth-service   # Single module

# Test
./mvnw test                             # All unit tests
./mvnw test -pl auth-service            # Module tests
./mvnw test -Dtest=AuthControllerTest   # Specific test

# Coverage
./mvnw jacoco:report                    # Generate report
./mvnw jacoco:check                     # Enforce thresholds
```

### 12.3 Database Commands

```bash
# Connect to MySQL
mysql -h localhost -P 3306 -u root -p citicore_authdb

# Common queries
SHOW DATABASES;
USE citicore_authdb;
SHOW TABLES;
SELECT * FROM users WHERE email = 'test@test.com';
SELECT * FROM flyway_schema_history ORDER BY installed_rank DESC LIMIT 10;
```

### 12.4 Observability

```bash
# Prometheus: http://localhost:9090
# Grafana: http://localhost:3000 (admin/admin)
# Jaeger: http://localhost:16686
# Zipkin: http://localhost:9411
# Mailpit UI: http://localhost:8025
# MinIO Console: http://localhost:9001
# Eureka Dashboard: http://localhost:8761
```

---

## Document Control

| Version | Date | Author | Changes |
|---------|------|--------|---------|
| 1.0 | 2026-11-19 | Architecture Team | Initial Local Development Guide |
| 2.0 | 2026-12-14 | Architecture Team | Added native Windows/WSL2 setup, corrected Docker as alternative |

---

**END OF DOCUMENT**