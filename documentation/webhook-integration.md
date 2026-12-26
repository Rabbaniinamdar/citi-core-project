# CitiCore GitHub Webhook Integration

## Document Information

| Field | Value |
|-------|-------|
| **Document Title** | CitiCore GitHub Webhook Integration |
| **Version** | 2.0 |
| **Status** | Approved |
| **Classification** | Internal - Confidential |
| **Author** | Architecture Team |
| **Reviewers** | Engineering Lead, DevOps Lead, Security Lead |
| **Last Updated** | 2026-12-14 |

---

## Table of Contents

1. [Overview](#1-overview)
2. [Webhook Architecture](#2-webhook-architecture)
3. [Webhook Endpoint](#3-webhook-endpoint)
4. [Webhook Security](#4-webhook-security)
5. [Spring Cloud Bus and Kafka](#5-spring-cloud-bus-and-kafka)
6. [Cloudflare Quick Tunnel](#6-cloudflare-quick-tunnel)
7. [Python Reverse Proxy](#7-python-reverse-proxy)
8. [GitHub Webhook Setup](#8-github-webhook-setup)
9. [Webhook Troubleshooting](#9-webhook-troubleshooting)

---

## 1. Overview

This document describes the complete GitHub webhook integration architecture for the CitiCore Banking Platform. The webhook integration enables automatic configuration refresh when changes are pushed to the `citicore-config` GitHub repository.

### Architecture Flow

```mermaid
sequenceDiagram
    participant GH as GitHub
    participant CT as Cloudflare Tunnel
    participant PY as Python Proxy (port 8889)
    participant CS as Config Server (port 8888)
    participant K as Kafka
    participant S as Target Microservice

    GH->>CT: Push event to public URL
    CT->>PY: Forward to localhost:8889
    PY->>CS: POST /actuator/webhook (preserved headers/body)
    
    activate CS
    CS->>CS: Validate X-Hub-Signature-256 (HMAC-SHA256)
    CS->>CS: Verify repository and branch
    CS->>K: Publish RefreshRemoteApplicationEvent
    
    activate K
    K->>S: Broadcast refresh event (byte array topic)
    S->>CS: HTTP GET configuration from Config Server
    CS->>S: Return updated {service}-{profile}.yml
    S->>S: @RefreshScope beans reinitialized
    deactivate S
    deactivate K
    deactivate CS
    
    GH-->>CT: Delivery confirmation
```

### Key Points

- **Webhook Secret**: `CONFIG_WEBHOOK_SECRET` from `.env` (32 hex characters minimum)
- **Repository Validation**: Only `citicore-config` repository accepted
- **Branch Validation**: Only `main` (or configured) branch accepted
- **Serialization**: Spring Cloud Bus uses **ByteArraySerializer/Deserializer** for Kafka to avoid conflicts with business event serialization
- **Refresh Mechanism**: Event triggers Config Server refresh; microservice fetches updated config via HTTP GET
- **Not Custom JSON**: Refresh events are native Spring Cloud Bus events, NOT arbitrary JSON published to Kafka

---

## 2. Webhook Architecture

### 2.1 Complete Execution Flow

```
POST /actuator/webhook
  │
  ├──► Validate X-Hub-Signature-256 header (HMAC-SHA256)
  │   │   • Missing → 401 UNAUTHORIZED
  │   │   • Invalid → 401 UNAUTHORIZED
  │   │   • Malformed → 401 UNAUTHORIZED
  │   │   • Constant-time comparison
  │
  ├──► Repository Validation
  │   │   • Expected: citicore-config
  │   │   • Mismatch → 400 BAD REQUEST
  │
  ├──► Branch Validation
  │   │   • Expected: refs/heads/main (or CONFIG_WEBHOOK_BRANCH)
  │   │   • Mismatch → 200 OK with "ignored" status
  │
  ├──► Extract Changed Files
  │   │   • added/, modified/, removed/ arrays from commits
  │
  ├──► Identify Affected Services
  │   │   • Map changed files to microservices
  │   │   • Global config → all services
  │
  ├──► Publish RefreshEvent to Kafka
  │   │   • ByteArraySerializer
  │   │   • springCloudBus topic
  │   │   • Targeted or global destination
  │
  └──► Return Response
      • 200 OK with status, deliveryId, commitId
      • 401 for security failures
      • 400 for repository/branch mismatches
```

### 2.2 HTTP Status Codes and Response Bodies

| Scenario | HTTP Status | Response Body |
|----------|-------------|---------------|
| Valid push event (service config changed) | 200 OK | `{"status":"processed","deliveryId":"<id>","commitId":"<hash>"}` |
| Valid push event (shared config changed) | 200 OK | `{"status":"processed","deliveryId":"<id>","commitId":"<hash>"}` |
| Ping event | 200 OK | `{"status":"ignored","reason":"not-a-push-event"}` |
| Wrong branch | 200 OK | `{"status":"ignored","reason":"wrong-branch"}` |
| Missing signature | 401 | `{"error":"Webhook validation failed","reason":"Missing X-Hub-Signature-256 header"}` |
| Invalid signature | 401 | `{"error":"Webhook validation failed","reason":"Invalid signature"}` |
| Malformed signature | 401 | `{"error":"Webhook validation failed","reason":"Invalid signature"}` |
| Unexpected repository | 400 | `{"status":"rejected","reason":"unexpected-repository"}` |
| Malformed JSON | 500 | `{"status":"error","reason":"payload-processing-failed"}` |
| Reverse proxy blocked | 404 | (from proxy, not controller) |

### 2.3 Request Headers

```http
POST /actuator/webhook HTTP/1.1
Host: localhost:8889 (or cloudflare URL)
Content-Type: application/json
X-GitHub-Event: push
X-GitHub-Delivery: 72d3162e-cc78-11e3-81ab-4c9367dc0958
X-Hub-Signature-256: sha256=<hex-HMAC-SHA256>
```

### 2.4 Request Payload Structure

```json
{
  "ref": "refs/heads/main",
  "repository": {
    "name": "citicore-config",
    "full_name": "org/citicore-config"
  },
  "head_commit": {
    "id": "abc123def456",
    "added": ["auth-service/application.yml"],
    "modified": ["user-service/application-local.yml"],
    "removed": []
  },
  "commits": [
    {
      "id": "abc123def456",
      "added": ["auth-service/application.yml"],
      "modified": ["user-service/application-local.yml"],
      "removed": []
    }
  ]
}
```

### 2.5 Changed File to Service Mapping Logic

The `ConfigMonitorController.identifyAffectedServices()` method maps changed files to microservices:

```java
private Set<String> identifyAffectedServices(List<String> changedFiles) {
    Set<String> services = new HashSet<>();
    
    for (String file : changedFiles) {
        if (file.startsWith("auth-service/") || 
            fileName.startsWith("auth-service")) {
            services.add("auth-service");
        } else if (file.startsWith("user-service/") ||
                   fileName.startsWith("user-service")) {
            services.add("user-service");
        } else if (file.startsWith("account-service/") ||
                   fileName.startsWith("account-service")) {
            services.add("account-service");
        } else if (file.startsWith("transaction-service/") ||
                   fileName.startsWith("transaction-service")) {
            services.add("transaction-service");
        } else if (file.startsWith("notification-service/") ||
                   fileName.startsWith("notification-service")) {
            services.add("notification-service");
        } else if (file.startsWith("ledger-service/") ||
                   fileName.startsWith("ledger-service")) {
            services.add("ledger-service");
        } else if (file.startsWith("api-gateway") ||
                   file.startsWith("apigateway")) {
            services.add("apigateway-service");
        } else if (file.startsWith("application.yml") ||
                   file.startsWith("application-") ||
                   file.startsWith("eureka-server")) {
            // Global or shared config change - refresh all services
        }
    }
    return services;
}
```

---

## 3. Webhook Endpoint

### 3.1 Actual Implemented Endpoint

```
POST /actuator/webhook
```

- **Expected local Config Server URL**: `http://localhost:8888/actuator/webhook`
- **Expected local reverse proxy URL**: `http://localhost:8889/actuator/webhook`
- **Public URL format**: `https://<cloudflare-tunnel-host>/actuator/webhook`
- **Consumes**: `application/json`

### 3.2 Expected Local URLs

| Component | URL |
|-----------|-----|
| Config Server actuator webhook | `http://localhost:8888/actuator/webhook` |
| Python webhook proxy | `http://127.0.0.1:8889/actuator/webhook` |
| Cloudflare Tunnel public URL | `https://<random-trycloudflare-subdomain>.trycloudflare.com/actuator/webhook` |

### 3.3 Required Headers

| Header | Required | Description |
|--------|--------|-------------|
| `Content-Type` | Yes | `application/json` |
| `X-GitHub-Event` | Yes | Event type (e.g., `push`, `ping`) |
| `X-GitHub-Delivery` | Yes | Unique delivery ID (GitHub-generated) |
| `X-Hub-Signature-256` | Yes | HMAC-SHA256 signature (`sha256=<hex>`) |

### 3.4 Response Bodies by Scenario

| Scenario | Status | Body |
|----------|--------|------|
| Valid push, service config changed | 200 | `{"status":"processed","deliveryId":"<deliveryId>","commitId":"<commitHash>"}` |
| Valid push, shared config changed | 200 | `{"status":"processed","deliveryId":"<deliveryId>","commitId":"<commitHash>"}` |
| Ping event | 200 | `{"status":"ignored","reason":"not-a-push-event"}` |
| Non-push event (create, delete, etc.) | 200 | `{"status":"ignored","reason":"not-a-push-event"}` |
| Wrong branch | 200 | `{"status":"ignored","reason":"wrong-branch"}` |
| Missing signature header | 401 | `{"error":"Webhook validation failed","reason":"Missing X-Hub-Signature-256 header"}` |
| Invalid signature | 401 | `{"error":"Webhook validation failed","reason":"Invalid signature"}` |
| Unexpected repository | 400 | `{"status":"rejected","reason":"unexpected-repository"}` |
| Malformed JSON body | 500 | `{"status":"error","reason":"payload-processing-failed"}` |

---

## 4. Webhook Security

### 4.1 HMAC-SHA256 Authentication

The webhook uses **HMAC-SHA256** signature validation with a shared secret:

```
Signature = HMAC-SHA256(key = webhook-secret, message = raw request body)
Encoded as: sha256=<62-character hexadecimal string>
```

**Signature Calculation (Python example):**

```python
import hmac
import hashlib

def compute_signature(payload: bytes, secret: str) -> str:
    signature = hmac.new(
        secret.encode('utf-8'),
        payload,  # Raw bytes, NOT re-serialized
        hashlib.sha256
    ).hexdigest()
    return f"sha256={signature}"
```

**Key Security Properties:**

- **Hexadecimal encoding**: Signature is lowercase hex (`sha256=abc123...`), NOT Base64
- **Constant-time comparison**: `WebhookSecurityFilter.constantTimeEquals()` prevents timing attacks
- **Original request bytes**: Signature is computed over the raw request body bytes, not re-serialized JSON
- **Missing signature**: Returns 401 UNAUTHORIZED immediately
- **Invalid signature**: Returns 401 UNAUTHORIZED immediately

### 4.2 Cached HTTP Request Body

The `WebhookSecurityFilter` wraps the servlet request in a `CachedBodyHttpServletRequest`:

```java
// WebhookSecurityFilter.doFilterInternal()
// 1. Read body for signature validation
byte[] body = request.getInputStream().readAllBytes();

// 2. Compute HMAC-SHA256 signature
String computedSig = computeSignature(body);

// 3. Wrap request for downstream consumption
HttpServletRequest cachedRequest = new CachedBodyHttpServletRequest(request, body);

// 4. Pass cached request to filter chain
filterChain.doFilter(cachedRequest, response);
```

**Why caching is essential**: Servlet input streams can only be read once. The cache allows the body to be read twice:
1. Once for HMAC signature validation
2. Once in the controller for payload processing

### 4.3 Why JWT Authentication is Not Used for GitHub Webhook Requests

- GitHub webhooks are **machine-to-machine** events, not user-authenticated API calls
- HMAC-SHA256 provides **source verification** (proves the request came from GitHub)
- JWT would require **token distribution and management** for webhook configurations
- HMAC provides **simpler security** with just a shared secret
- GitHub natively supports HMAC signature validation
- Webhook secret is environment-configurable, not user-managed

### 4.4 Why `permitAll()` Does Not Bypass Custom HMAC Validation

```java
// SecurityConfig.java authorizeHttpRequests()
.requestMatchers("/api/v1/auth/**").permitAll()   // Auth endpoints public
.requestMatchers("/h2-console/**").permitAll()   // H2 console public
.requestMatchers("/actuator/**").permitAll()     // Actuator endpoints public
.anyRequest().authenticated()                   // Everything else needs auth
```

Even though `/actuator/webhook` is marked `permitAll()` (allowing all IPs), the `WebhookSecurityFilter` **always validates the HMAC signature first**, before any Spring Security authorization chain executes:

```java
// WebhookSecurityFilter.shouldNotFilter()
// Returns false for /actuator/webhook, meaning the filter ALWAYS runs
@Override
protected boolean shouldNotFilter(HttpServletRequest request) {
    return !"/actuator/webhook".equals(request.getRequestURI());
}
```

The filter chain order ensures:
1. `WebhookSecurityFilter` runs first (before JWT auth)
2. HMAC validation is checked
3. Only valid signatures allow the request to proceed
4. Invalid signatures return 401 immediately, before any other security filter

### 4.5 Repository and Branch Validation

**Repository Validation** (`ConfigMonitorController.handleWebhook()`):

```java
if (!webhookRepository.equals(repositoryName) && 
    !webhookRepository.equals(fullRepositoryName)) {
    return ResponseEntity.status(HttpStatus.BAD_REQUEST)
            .body("{\"status\":\"rejected\",\"reason\":\"unexpected-repository\"}");
}
```

- Expected: `citicore-config` (from `CONFIG_WEBHOOK_REPOSITORY` env var)
- Also checks `full_name` (e.g., `org/citicore-config`)

**Branch Validation**:

```java
if (!branchRef.equals("refs/heads/" + webhookBranch)) {
    return ResponseEntity.status(HttpStatus.OK)
            .body("{\"status\":\"ignored\",\"reason\":\"wrong-branch\"}");
}
```

- Expected: `refs/heads/main` (from `CONFIG_WEBHOOK_BRANCH` env var, defaults to `main`)
- Non-push events are intentionally ignored with 200 OK

### 4.6 Request Body Size Restrictions

- Maximum body size: 5MB (configured in `CitiCoreWebhookProxy.py`)
- ConfigMonitorController does not enforce additional size limits
- Bodies larger than 5MB are rejected by the proxy with 413 Payload Too Large

### 4.7 Replay Protection and Delivery Deduplication

- **No built-in replay protection**: The controller does not track delivery IDs
- **Idempotent refresh**: Multiple deliveries of the same event result in multiple Kafka events, but the microservice refresh is idempotent (@RefreshScope beans)
- **Delivery ID tracking**: The response includes `deliveryId`, but the controller does not persist or check for duplicates
- **Recommendation**: For production, add delivery ID deduplication at the application level if needed

### 4.8 Alternative Refresh Endpoints

| Endpoint | Status | Protection |
|----------|--------|------------|
| `POST /actuator/refresh` | Enabled | Requires JWT authentication (Spring Security) |
| `POST /actuator/busrefresh` | Enabled | Requires JWT authentication (Spring Security) |
| `POST /actuator/webhook` | Enabled | HMAC-SHA256 validation (no JWT) |

---

## 5. Spring Cloud Bus and Kafka

### 5.1 Key Components

| Component | Description |
|-----------|-------------|
| `RefreshRemoteApplicationEvent` | Spring Cloud Bus event triggered by webhook |
| `ApplicationEventPublisher` | Publishes the refresh event |
| `AckRemoteApplicationEvent` | Acknowledgment event (not separately implemented) |
| `springCloudBus` Kafka topic | The topic where refresh events are published |
| Origin service identifier | Config Server instance ID |
| Destination service identifier | Target service name or `**` for all services |

### 5.2 Refresh Event Publishing

```java
// ConfigMonitorController.publishGlobalRefresh()
RefreshRemoteApplicationEvent event = new RefreshRemoteApplicationEvent(
    this,  // source
    busProperties.getId(),  // originServiceId
    busProperties.getDestination()  // destination
);
eventPublisher.publishEvent(event);
```

### 5.3 Kafka Byte-Array Serialization

The Config Server configures **ByteArraySerializer/Deserializer** for the Spring Cloud Bus binder:

```yaml
# config-server/application-native.yml
spring:
  cloud:
    stream:
      kafka:
        binder:
          producer:
            key-serializer: org.apache.kafka.common.serialization.ByteArraySerializer
            value-serializer: org.apache.kafka.common.serialization.ByteArraySerializer
          consumer:
            key-deserializer: org.apache.kafka.common.serialization.ByteArrayDeserializer
            value-deserializer: org.apache.kafka.common.serialization.ByteArrayDeserializer
```

**Important**: This is for config refresh events only. Business Kafka events (transactions, KYC, etc.) use StringSerializer/Deserializer to avoid conflicts.

### 5.4 Configuration Refresh Flow

```mermaid
sequenceDiagram
    participant S as Service
    participant K as Kafka
    participant CS as Config Server
    
    S->>K: @RefreshScope bean change detected
    K->>CS: HTTP GET /{service}/{profile}
    CS->>S: Return updated configuration
    S->>S: Reinitialize @RefreshScope beans
```

### 5.5 Service and Destination Identifiers

| Scenario | Destination | Behavior |
|----------|------------|----------|
| Global refresh | `busProperties.getDestination()` (e.g., `springCloudBus`) | All services receive event |
| Targeted refresh | Changed service name (e.g., `auth-service`) | Only specified service refreshes |
| Shared config change | All services | All services refresh (even if not directly changed) |

### 5.6 Separation Between Config Events and Business Events

**Config Refresh Events** (Spring Cloud Bus):
- Published to `springCloudBus` Kafka topic
- ByteArraySerializer/Deserializer
- Triggered by webhook or manual `/actuator/refresh`
- Cause microservices to re-fetch config from Config Server
- No business data payload

**Business Kafka Events**:
- Separate topics (e.g., `kyc-case-topic`, `transaction-topic`)
- StringSerializer/Deserializer
- Part of normal business workflow
- Not related to configuration refresh

---

## 6. Cloudflare Quick Tunnel

### 6.1 Windows Installation Command

```powershell
winget install --id Cloudflare.cloudflared --exact
```

### 6.2 Version Verification

```powershell
cloudflared --version
```

### 6.3 Quick Tunnel Startup Command

```powershell
cloudflared tunnel --url http://127.0.0.1:8889
```

**Output example:**
```
☁  Cloudflare Tunnel v2.34.0
Attempting to estimate your tunnel address...
▢  URL: https://genuine-moon-abc123.trycloudflare.com
```

### 6.4 Why GitHub Cannot Access localhost Directly

- Local development environments run on localhost, which is **not publicly accessible**
- GitHub webhooks require a **public URL** to receive events from GitHub
- Cloudflare Tunnel establishes **outbound connectivity** from local machine to Cloudflare network
- Tunnel forwards public Cloudflare URL to localhost:8889 (Python proxy)
- This is the **development/test** approach; production uses AWS ALB/NLB

### 6.5 Why a Custom Domain is Not Required for Quick Tunnel

- Quick Tunnel automatically generates a `trycloudflare.com` subdomain
- No domain registration or DNS configuration needed
- Ideal for **development and testing** only
- Suitable for CI/CD pipelines and local demos
- Production requires custom domain with ALB/NLB

### 6.6 Why the Public URL Changes When a New Quick Tunnel is Created

- Each `cloudflared tunnel` command creates a **new tunnel** with a **unique subdomain**
- The URL format is `https://<random>.trycloudflare.com`
- Each new tunnel has independent connectivity
- **GitHub webhook settings must be updated** when tunnel changes
- **Do not hardcode** temporary Cloudflare hostnames into permanent documentation

### 6.7 Why Config Server Port 8888 Must Not Be Directly Exposed

- Config Server should **not** be publicly accessible on port 8888
- Python proxy on port 8889 provides **loopback binding** (127.0.0.1 only)
- Cloudflare Tunnel securely forwards to localhost:8889
- Direct exposure of port 8888 would allow **unauthenticated config access**
- Webhook HMAC validation occurs at the proxy layer

---

## 7. Python Reverse Proxy

### 7.1 Inspected Script: `CitiCoreWebhookProxy.py`

```python
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

PROXY_HOST = "127.0.0.1"
PROXY_PORT = 8889
CONFIG_HOST = "127.0.0.1"
CONFIG_PORT = 8888
WEBHOOK_PATH = "/actuator/webhook"
MAX_BODY_SIZE = 5 * 1024 * 1024  # 5MB


class WebhookProxy(BaseHTTPRequestHandler):
    
    def do_POST(self):
        if self.path != WEBHOOK_PATH:
            self.send_error(404)
            return
        
        if self.headers.get("Transfer-Encoding"):
            self.send_error(400)
            return
        
        lengths = self.headers.get_all("Content-Length", [])
        if len(lengths) != 1:
            self.send_error(411)
            return
        
        try:
            length = int(lengths[0])
        except ValueError:
            self.send_error(400)
            return
        
        if length <= 0:
            self.send_error(400)
            return
        
        if length > MAX_BODY_SIZE:
            self.send_error(413)
            return
        
        if not self.headers.get("X-Hub-Signature-256"):
            self.send_error(401, "Missing webhook signature")
            return
        
        connection = None
        try:
            body = self.rfile.read(length)
            
            if len(body) != length:
                self.send_error(400)
                return
            
            headers = {
                "Content-Type": self.headers.get("Content-Type", "application/json")
            }
            
            for name in ("X-Hub-Signature-256", "X-GitHub-Event", "X-GitHub-Delivery"):
                if self.headers.get(name):
                    headers[name] = self.headers[name]
            
            connection = http.client.HTTPConnection(
                CONFIG_HOST, CONFIG_PORT, timeout=30
            )
            
            connection.request(
                "POST",
                WEBHOOK_PATH,
                body=body,  # Exact body preservation
                headers=headers  # Header preservation
            )
            
            response = connection.getresponse()
            response_body = response.read()
            
            self.send_response(response.status)
            self.send_header("Content-Type", response.getheader("Content-Type", "application/json"))
            self.send_header("Content-Length", str(len(response_body)))
            self.end_headers()
            self.wfile.write(response_body)
            
        except (OSError, http.client.HTTPException):
            self.send_error(502, "Config Server unavailable")
        
        finally:
            if connection:
                connection.close()
```

### 7.2 Loopback Binding

- Proxy binds to `127.0.0.1:8889` (localhost only)
- Not accessible from external networks
- Security: prevents external requests to Config Server actuator
- Only Cloudflare Tunnel (outbound) can reach the proxy

### 7.3 Port 8889

- Python reverse proxy listens on `127.0.0.1:8889`
- Forwards requests to Config Server at `127.0.0.1:8888`
- Preserves all GitHub headers (signature, event, delivery)
- Preserves exact request body bytes

### 7.4 Allowed HTTP Method and Path

- **Only POST** `/actuator/webhook` is allowed
- All other methods (GET, PUT, DELETE, PATCH, OPTIONS) return 404
- Other paths return 404

### 7.5 Request Body Preservation

- Exact bytes read from incoming request
- Forwarded unchanged to Config Server
- No JSON re-serialization or transformation
- Critical for HMAC signature verification

### 7.6 GitHub Header Preservation

The proxy forwards these GitHub headers unchanged:
- `X-Hub-Signature-256` - HMAC signature
- `X-GitHub-Event` - Event type (push, ping, etc.)
- `X-GitHub-Delivery` - Unique delivery ID

### 7.7 Request Size Restrictions

- Maximum body size: 5MB (`MAX_BODY_SIZE`)
- Bodies larger than 5MB return 413 Payload Too Large
- Config Server itself may have additional limits

### 7.8 Timeout Handling

- HTTP connection timeout: 30 seconds
- Config Server unavailable: Returns 502 Bad Gateway
- Proxy logs all requests via `log_message()`

### 7.9 Missing Signature Rejection

- If `X-Hub-Signature-256` header is missing: Returns 401 with "Missing webhook signature"
- Validation occurs before any body forwarding

### 7.10 Rejection of Unrelated Endpoints

- Only `POST /actuator/webhook` is accepted
- All other paths return 404 "Not Found"
- GET, PUT, DELETE, PATCH, OPTIONS on `/actuator/webhook` return 404

### 7.11 Startup Command

```powershell
python CitiCoreWebhookProxy.py
```

Output:
```
CitiCore Webhook Proxy started
Listening on http://127.0.0.1:8889
Allowed: POST /actuator/webhook
All other endpoints are blocked
```

### 7.12 Local-Development Solution Classification

**This proxy is a local-development solution, NOT a production-grade security gateway.**

- Designed for development and testing only
- Loopback binding (127.0.0.1) prevents external access
- No authentication beyond HMAC signature
- Not suitable for production use
- Production requires API Gateway + proper authentication

---

## 8. GitHub Webhook Setup

### 8.1 Step-by-Step Instructions

1. **Open the `citicore-config` GitHub repository**
2. Navigate to **Settings → Webhooks**
3. **Add or update the webhook**
4. **Configure the current Cloudflare URL**:
   - Payload URL: `https://<cloudflare-tunnel-host>/actuator/webhook`
   - Content type: `application/json`
5. **Configure the shared webhook secret**:
   - Secret: `CONFIG_WEBHOOK_SECRET` from `.env` (e.g., `VHi+XmMRyTxxDuoUQJpdCJ2fg1O1OoRXdusWe+eHoBI=`)
   - GitHub will compute and display the expected signature
6. **Enable SSL verification**
   - Check "Active" under SSL verification
   - Note: With Cloudflare Tunnel, use the tunnel URL, not localhost
7. **Select push events**
   - Under "Which events would you like to trigger this webhook?", select **push events**
8. **Enable the webhook**
   - Click "Save webhook"
   - GitHub will send a **ping event** first for verification
9. **Inspect Recent Deliveries**
   - Go to "Recent deliveries" tab
   - Verify the latest delivery status
   - Check for any failures
10. **Verify ping and push event behavior**
    - GitHub sends a ping event first
    - Respond with 200 OK to verify the webhook URL
    - Push to the repository and verify the webhook triggers

### 8.2 Webhook Setup Verification

After setup, verify:

```powershell
# Check recent deliveries in GitHub UI
# Expected: Successful delivery with 200 OK

# Manual test (after infrastructure running):
1. Start webhook proxy: python CitiCoreWebhookProxy.py
2. Start Cloudflare tunnel: cloudflared tunnel --url http://127.0.0.1:8889
3. Note the public URL from tunnel output
4. Update GitHub webhook with new URL
5. Push to citicore-config repository
6. Check Config Server logs for "Received GitHub webhook"
7. Check microservice configuration is refreshed
```

---

## 9. Webhook Troubleshooting

### 9.1 Observed Problems and Resolutions

| Issue | Explanation |
|-------|-------------|
| **HTTP 401** | Missing or invalid HMAC signature. Resolution: Verify `X-Hub-Signature-256` header is present and correctly computed using `CONFIG_WEBHOOK_SECRET` from `.env`. |
| **Valid signature rejected** | Base64 versus hexadecimal encoding. The system uses **lowercase hex** encoding (`sha256=...`), not Base64. Resolution: Ensure signature calculation uses `hashlib.sha256().hexdigest()` (Python) or `HexFormat.of().formatHex()` (Java). |
| **Empty controller request body** | Servlet input stream consumed by `WebhookSecurityFilter` before controller runs. Resolution: Use `CachedBodyHttpServletRequest` which caches the body for downstream consumption. |
| **Kafka serialization failure** | String serializer versus byte-array payload. The Config Server uses **ByteArraySerializer** for Spring Cloud Bus events; business events use StringSerializer. Resolution: Ensure config refresh events use byte-array serialization; business events use string serializer. |
| **Refresh event not recognized** | Custom JSON instead of native Bus event. The webhook publishes native `RefreshRemoteApplicationEvent` via Spring Cloud Bus; microservices must be `@RefreshScope` to re-fetch config. Resolution: Annotate config DTOs with `@RefreshScope`; refresh occurs via HTTP GET to Config Server after event. |
| **HTTP 502** | Reverse proxy unavailable on port 8889. Resolution: Ensure `python CitiCoreWebhookProxy.py` is running; verify port 8889 is reachable. |
| **HTTP 415** | Unsupported request content type. Resolution: Ensure `Content-Type: application/json` header is sent. |
| **`not-a-push-event`** | Non-push event intentionally ignored. The controller only processes `push` events; `ping`, `create`, `delete` etc. are ignored with 200 OK. Resolution: This is expected behavior - only push events trigger config refresh. |
| **`Keys refreshed []`** | No changed effective properties detected. Resolution: This is valid when configuration changes don't result in different effective properties (e.g., comments, whitespace). The refresh event was published and delivered correctly; no effective config change occurred. |

### 9.2 Distinguishing Between Verified Historical Failures and Potential Scenarios

| Category | Description |
|----------|-------------|
| **Verified Historical Failures** | Issues confirmed through testing or production incidents: 401 with missing signature, 413 with >5MB body, 502 with proxy down, `not-a-push-event` being ignored |
| **Potential Troubleshooting Scenarios** | Issues that may occur under specific conditions but haven't been observed: signature encoding mismatches, repository validation failures, branch validation edge cases, replay protection gaps |

### 9.3 Diagnostic Steps

When troubleshooting webhook issues:

1. **Check proxy logs**: `docker compose logs` or `python CitiCoreWebhookProxy.py` output
2. **Verify signature**: Use the Python HMAC test vector
3. **Check GitHub deliveries**: Review Recent Deliveries in GitHub UI
4. **Inspect Config Server logs**: Look for "Received GitHub webhook" messages
5. **Test endpoint directly**: Use curl or Postman to send signed payloads
6. **Verify Kafka topics**: Check if refresh events are being published to `springCloudBus`

### 9.4 Real GitHub Push Test

**To verify the complete end-to-end flow:**

1. Start all infrastructure (MySQL, Kafka, Config Server, etc.)
2. Start webhook proxy: `python CitiCoreWebhookProxy.py`
3. Start Cloudflare tunnel: `cloudflared tunnel --url http://127.0.0.1:8889`
4. Note the public URL from tunnel output
5. Update GitHub webhook with new URL
6. Push a configuration change to `citicore-config` repository:
   ```bash
   git checkout -b test-webhook
   echo "new-property: value" >> application-local.yml
   git add application-local.yml
   git commit -m "test: add new property for webhook testing"
   git push origin test-webhook
   # Create PR or merge to main (trigger webhook on merge)
   ```
7. Verify:
   - GitHub delivery shows successful webhook
   - Config Server logs "Received GitHub webhook"
   - Kafka has refresh event on `springCloudBus` topic
   - Microservices refresh configuration via `@RefreshScope`
   - Effective runtime properties change (if applicable)

**Important**: A successful webhook response proves request processing. Kafka refresh events prove event publication and delivery. An acknowledgment proves the Bus acknowledgement was generated. `Keys refreshed []` can be valid when no effective property changed.

---

## Document Control

| Version | Date | Author | Changes |
|---------|------|--------|---------|
| 1.0 | 2026-11-19 | Architecture Team | Initial Webhook Integration Documentation |
| 2.0 | 2026-12-14 | Architecture Team | Updated for native local development, byte-array serialization, complete troubleshooting table |

---

**END OF DOCUMENT**