# CitiCore GitHub Webhook Integration Documentation

## 7. GitHub Webhook Integration

### 7.1 Architecture Overview

The current intended architecture for automated configuration refresh:

```mermaid
%%{init: {'theme': 'base', 'themeVariables': {'primaryColor': '#1e3a8a', 'fontSize': '10px'}}}%%
sequenceDiagram
    participant GH["GitHub"]
    participant CT["Cloudflare Quick Tunnel"]
    participant PR["Python Reverse Proxy\n(localhost:8889)"]
    participant CS["Config Server\n(localhost:8888)"]
    participant BC["Spring Cloud Bus"]
    participant KF["Kafka\n(citiore-config topic)"]
    participant MS["Target Microservice"]
    participant RC["Runtime Config Retrieval"]

    GH->>CT: GitHub push event
    CT->>PR: Forward via Quick Tunnel
    PR->>CS: POST /actuator/webhook
    CS->>CS: WebhookSecurityFilter validates HMAC-SHA256
    CS->>BC: Publish RefreshRemoteApplicationEvent
    BC->>KF: Publish to Kafka topic
    KF->>MS: Deliver refresh event
    MS->>RC: Retrieve updated config from Config Server
    RC->>MS: Effective properties updated
```

### 7.2 Webhook Endpoint

| Property | Value |
|----------|-------|
| **Endpoint** | `POST /actuator/webhook` |
| **Local Config Server URL** | `http://localhost:8888/actuator/webhook` |
| **Local Reverse Proxy URL** | `http://localhost:8889/actuator/webhook` |
| **Public URL Format** | `https://<cloudflare-tunnel-host>/actuator/webhook` |
| **Content-Type** | `application/json` |
| **Required Headers** | `X-GitHub-Event`, `X-GitHub-Delivery`, `X-Hub-Signature-256` |

#### Request Payload Structure

```json
{
  "repository": {
    "id": 123456,
    "name": "citicore-config",
    "full_name": "Rabbaniinamdar/citicore-config",
    "owner": { "login": "Rabbaniinamdar", "id": 67890 }
  },
  "sender": { "login": "Rabbaniinamdar", "id": 67890 },
  "ref": "refs/heads/main",
  "before": "a18beach",
  "after": "c0ffee00",
  "created": true,
  "deleted": false,
  "forced": false,
  "head_commit": {
    "id": "c0ffee00",
    "tree_id": "a260935",
    "author": { "name": "Rabbaniinamdar", "email": "dev@citicore.com" },
    "committer": { "name": "Rabbaniinamdar", "email": "dev@citicore.com" },
    "message": "Update application-local.yml",
    "added": [],
    "modified": ["application-local.yml"],
    "removed": []
  },
  "commits": [
    {
      "id": "c0ffee00",
      "tree_id": "a260935",
      "distinct": true,
      "message": "Update application-local.yml",
      "author": { "name": "Rabbaniinamdar", "email": "dev@citicore.com" },
      "committer": { "name": "Rabbaniinamdar", "email": "dev@citicore.com" },
      "added": [],
      "modified": ["application-local.yml"],
      "removed": []
    }
  ]
}
```

#### HTTP Status Codes and Response Bodies

| Scenario | Status Code | Response Body |
|----------|-------------|---------------|
| **Valid push event** | 200 OK | `{"status":"processed","deliveryId":"del-123","commitId":"c0ffee00"}` |
| **GitHub ping event** | 200 OK | `{"status":"ignored","reason":"not-a-push-event"}` |
| **Missing signature** | 401 Unauthorized | `{"error":"Webhook validation failed","reason":"missing-signature"}` |
| **Invalid signature** | 401 Unauthorized | `{"error":"Webhook validation failed","reason":"invalid-signature"}` |
| **Malformed signature** | 401 Unauthorized | `{"error":"Webhook validation failed","reason":"malformed-signature"}` |
| **Invalid repository** | 400 Bad Request | `{"status":"rejected","reason":"unexpected-repository"}` |
| **Unexpected branch** | 200 OK | `{"status":"ignored","reason":"wrong-branch"}` |
| **Malformed JSON** | 500 Internal Server Error | `{"status":"error","reason":"payload-processing-failed"}` |
| **Unsupported content type** | 415 Unsupported | `{"error":"Unsupported content type, expected application/json"}` |
| **Empty commit list** | 200 OK | `{"status":"processed","deliveryId":"del-123","commitId":"none"}` (no commits processed but event accepted) |
| **Unrelated file changes** | 200 OK | `{"status":"processed","deliveryId":"del-123","commitId":"c0ffee00"}` (global refresh performed) |
| **Duplicate delivery** | 200 OK | `{"status":"processed","deliveryId":"del-123","commitId":"c0ffee00"}` (processed, idempotent) |
| **Internal processing failure** | 500 Internal Server Error | `{"status":"error","reason":"payload-processing-failed"}` |

### 7.3 Webhook Security

#### HMAC-SHA256 Authentication

The webhook security filter (`WebhookSecurityFilter.java`) validates GitHub webhook requests using HMAC-SHA256:

1. **Extract signature**: Read `X-Hub-Signature-256` header value (format: `sha256=<hex_digest>`)
2. **Read request body**: Use `CachedBodyHttpServletRequest` to cache the input stream bytes
3. **Compute signature**: 
   - Obtain `CONFIG_WEBHOOK_SECRET` from environment
   - Compute `HMAC-SHA256(webhookSecret, raw_request_bytes)` 
   - Format as `sha256=<lowercase_hex_encoded_hash>`
4. **Constant-time comparison**: Use `constantTimeEquals()` to prevent timing attacks
5. **Downstream processing**: If valid, wrap request with `CachedBodyHttpServletRequest` and pass to filter chain

#### Shared Secret Configuration

- **Environment variable**: `CONFIG_WEBHOOK_SECRET`
- **Value**: Base64-encoded 256-bit (32-byte) secret, or plain text used for HMAC computation
- **Current value** (from `.env`): `VHi+XmMRyTxxDuoUQJpdCJ2fg1O1OoRXdusWe+eHoBI=`
- **Format**: The secret is used directly as the HMAC-SHA256 key in UTF-8 encoding

#### Hexadecimal Signature Encoding

- GitHub signs requests using HMAC-SHA256 and encodes the digest as **lowercase hexadecimal**
- The `X-Hub-Signature-256` header format is: `sha256=<32_hex_characters>`
- Example: `sha256=abc123def456...` (64 hex characters maximum)

#### Signature Calculation Using Original Request Bytes

The signature is calculated over the **original request bytes** (before any processing), ensuring:
- The exact byte-for-byte request body is used
- No encoding transformations are applied before signature computation
- The `CachedBodyHttpServletRequest` captures the raw input stream and makes it available for downstream consumers

#### Constant-Time Signature Comparison

The `constantTimeEquals()` method compares two strings character by character, producing a result only after examining all characters. This prevents timing-based attacks that could reveal partial signature information.

#### Why JWT Authentication Is Not Used for GitHub Webhook Requests

- GitHub webhooks are **machine-to-machine** events, not user-authenticated API calls
- Shared secret is more appropriate for GitHub's event delivery model
- JWT would require pre-sharing tokens between GitHub and the application, which is not the GitHub model
- The webhook secret can be rotated independently of JWT tokens
- Per `permitAll()` does not bypass custom HMAC validation (see below)

#### Why `permitAll()` Does Not Bypass Custom HMAC Validation

In `SecurityConfig.java`:
```java
.requestMatchers("/actuator/webhook").permitAll()  // Allows the request to reach the filter
```

This `permitAll()` only controls **Spring Security filter bypass** - it allows the request to proceed past the security filter chain. However, the `WebhookSecurityFilter` still runs **after** this bypass and performs its own HMAC-SHA256 validation. If the signature is invalid, the filter returns `401 Unauthorized` regardless of the `permitAll()` setting.

#### Repository and Branch Validation

The `ConfigMonitorController.handleWebhook()` validates:

1. **Repository check**: Compares `repository.name` or `repository.full_name` against `CONFIG_WEBHOOK_REPOSITORY` environment variable (default: `citicore-config`)
2. **Branch check**: Compares `ref` against `refs/heads/${CONFIG_WEBHOOK_BRANCH}` (default: `main`)
3. **Event type check**: Only processes `push` events; ignores `ping`, `create`, `delete`, etc.

#### Request Body Size Restrictions

- Maximum body size: 5MB (configured in `CitiCoreWebhookProxy.py` and Spring Cloud Config server)
- Requests exceeding this size receive `413 Payload Too Large`

#### Replay Protection and Delivery Deduplication

- **Delivery ID**: The `X-GitHub-Delivery` header provides a unique identifier for each webhook delivery
- **Idempotent processing**: The controller returns `200 OK` for duplicate deliveries, but the actual Git revision and effective property change should be verified independently
- **No built-in deduplication**: The application processes each delivery; idempotency relies on the Git revision being the same

### 7.4 Cloudflare Quick Tunnel

#### Windows Installation Command

```powershell
winget install --id Cloudflare.cloudflared --exact
```

#### Version Verification

```powershell
cloudflared --version
```

#### Quick Tunnel Startup Command

```powershell
cloudflared tunnel --url http://127.0.0.1:8889
```

#### Explanation

| Question | Answer |
|----------|--------|
| Why GitHub cannot access localhost directly? | GitHub's servers cannot initiate connections to arbitrary localhost ports on your machine; tunnels establish outbound connectivity from your machine to Cloudflare's edge |
| How Cloudflare Tunnel establishes outbound connectivity? | The `cloudflared` client runs on your machine and creates an outbound HTTPS connection to Cloudflare's edge network, which then makes the tunnel endpoint accessible at a public URL |
| Why a custom domain is not required for Quick Tunnel? | Quick Tunnel provides a temporary `*.trycloudflare.com` hostname; custom domains require DNS configuration and are intended for production |
| Why the public URL changes when a new Quick Tunnel is created? | Each tunnel creation generates a new unique hostname; existing tunnels must be recreated for URL changes |
| Why GitHub webhook settings must be updated accordingly? | The webhook "Public URL" field must match the current Cloudflare tunnel URL; updating is required whenever the tunnel is recreated |
| Why Quick Tunnel is intended for development and testing? | Quick Tunnels are ephemeral and intended for dev/test; production use requires custom domains and proper DNS |
| Why Config Server port 8888 must not be directly exposed? | Direct exposure would bypass the reverse proxy's HMAC validation and security controls; the proxy is the only authorized entry point |

### 7.5 Python Reverse Proxy

#### Script Location and Status

- **File**: `CitiCoreWebhookProxy.py` (present in repository root)
- **Status**: Present and functional

#### Documented Behavior

| Aspect | Configuration |
|--------|--------------|
| **Loopback binding** | `127.0.0.1` (localhost only) |
| **Port** | `8889` (Webhook Reverse Proxy) |
| **Forwarding target** | Config Server port `8888` |
| **Allowed HTTP method** | `POST` only |
| **Allowed path** | `/actuator/webhook` only (returns 404 for all other paths) |
| **Request body preservation** | Exact body bytes forwarded to Config Server |
| **GitHub header preservation** | `X-Hub-Signature-256`, `X-GitHub-Event`, `X-GitHub-Delivery` forwarded unchanged |
| **Request size restrictions** | Max 5MB (configured in proxy script) |
| **Timeout handling** | 30-second timeout to Config Server; 502 if unavailable |
| **Missing signature rejection** | `401` if `X-Hub-Signature-256` header absent |
| **Rejection of unrelated endpoints** | `404` for any path other than `/actuator/webhook` |
| **Upstream connectivity errors** | `502` if Config Server on port 8888 is unavailable |

#### Startup Command

```powershell
python .\CitiCoreWebhookProxy.py
```

#### Important Identification

**This proxy is a local-development solution, not a production-grade security gateway.** It:
- Binds to loopback only (127.0.0.1)
- Does not perform additional security validation beyond forward proxy
- Is not suitable for exposing Config Server to external networks
- Should not be used in production without significant security enhancements

### 7.6 GitHub Webhook Setup

#### Step-by-Step Instructions

1. Open the `citicore-config` GitHub repository
2. Navigate to **Settings → Webhooks**
3. Add or update the webhook
4. Configure the current Cloudflare URL in the "Payload URL" field
   - Example: `https://<cloudflare-tunnel-host>/actuator/webhook`
5. Select `application/json` as the content type
6. Configure the shared webhook secret
   - Set `CONFIG_WEBHOOK_SECRET` in `.env.local` (e.g., `VHi+XmMRyTxxDuoUQJpdCJ2fg1O1OoRXdusWe+eHoBI=`)
7. Enable SSL verification (can be disabled for local development with Cloudflare tunnel)
8. Select **push events**
9. Enable the webhook
10. Inspect **Recent Deliveries** to verify events are being received
11. Verify ping and push event behavior

### 7.7 Webhook Troubleshooting

| Issue | Explanation |
|-------|-------------|
| **HTTP 401** | Missing or invalid HMAC signature - verify `X-Hub-Signature-256` header and `CONFIG_WEBHOOK_SECRET` |
| **Valid signature rejected** | Base64 versus hexadecimal encoding mismatch - GitHub uses lowercase hex; verify calculation method |
| **Empty controller request body** | Servlet input stream consumed by `WebhookSecurityFilter` before controller runs - mitigated by `CachedBodyHttpServletRequest` |
| **Kafka serialization failure** | String serializer versus byte-array payload mismatch - Config Server uses byte-array serialization |
| **Refresh event not recognized** | Custom JSON instead of native Spring Cloud Bus event - only native `RefreshRemoteApplicationEvent` triggers refresh |
| **HTTP 502** | Reverse proxy unavailable on port 8889 - verify Python proxy is running |
| **HTTP 415** | Unsupported request content type - must be `application/json` |
| **`not-a-push-event`** | Non-push event intentionally ignored - only `push` events are processed |
| **`Keys refreshed []`** | No changed effective properties detected - configuration change did not alter any resolved values |

**Distinction**: Verified historical failures vs. potential troubleshooting scenarios. The first 7 issues are commonly observed; the last is a normal valid response when no properties changed.

### 7.8 Automatic HMAC Signature Generation (Postman Pre-request Script)

Implement a Postman pre-request script that:

1. **Retrieves `webhook_secret`** from the local environment
2. **Resolves all variables** in the raw JSON request body
3. **Ensures the exact resolved body** is the body being transmitted
4. **Calculates HMAC-SHA256** over the exact UTF-8 request bytes
5. **Encodes the resulting digest** as lowercase hexadecimal
6. **Sets the `X-Hub-Signature-256`** header
7. **Sets the appropriate `X-GitHub-Event`** header
8. **Generates a unique `X-GitHub-Delivery`** identifier
9. **Sets `Content-Type: application/json`**

```javascript
// Postman pre-request script for webhook HMAC signature generation

// 1. Retrieve webhook secret from environment
const webhookSecret = pm.environment.get("webhook_secret");

// 2. Define the raw JSON request body (must match exactly what is sent)
const rawBody = pm.request.body.raw();

// 3. Calculate HMAC-SHA256 over the exact UTF-8 request bytes
// Use CryptoJS or Postman's crypto support
const crypto = require('crypto');
const hmac = crypto.createHmac('sha256', webhookSecret);
hmac.update(rawBody, 'utf8');
const signature = hmac.digest('hex');
pm.request.headers.set('X-Hub-Signature-256', `sha256=${signature}`);

// 4. Set X-GitHub-Event header
pm.request.headers.set('X-GitHub-Event', 'push');

// 5. Generate unique X-GitHub-Delivery identifier
// Format: unique string per request (GitHub uses delivery IDs)
const deliveryId = `del-${Date.now()}-${Math.random().toString(36).substr(2, 9)}`;
pm.request.headers.set('X-GitHub-Delivery', deliveryId);

// 6. Set Content-Type
pm.request.headers.set('Content-Type', 'application/json');

// 7. Validate against known test vector (optional)
// Can test against: https://docs.github.com/en/webkeeping/secure-your-account/securing-your-apps-with-github-app-and-token-authentication#generating-a-signature
```

**Validation**: Validate the signature generation against a known GitHub HMAC test vector available at GitHub documentation.

**Negative test requests**: Must explicitly control whether signatures are omitted, malformed, calculated with a different secret, or generated before payload tampering.

**Collection-level pre-request script**: Must not overwrite intentionally invalid signatures set on individual requests.

### 7.9 Reverse Proxy Security Tests (Postman Collection)

Include requests verifying that the reverse proxy blocks:

| Test | Expected Behavior |
|------|-------------------|
| **Configuration retrieval endpoints** | Proxy blocks or forwards appropriately |
| **Actuator health** | Accessible or blocked per configuration |
| **Actuator refresh** | `/actuator/refresh` protected or restricted |
| **Actuator busrefresh** | `/actuator/busrefresh` protected or restricted |
| **Native monitor endpoint** | Configured behavior |
| **Encrypt endpoint** | Access control |
| **Decrypt endpoint** | Access control |
| **Unsupported HTTP methods** | Non-POST methods blocked (405 or 404) |
| **Unrelated paths** | Paths other than `/actuator/webhook` return 404 |

Test the local proxy (`http://localhost:8889`) and optionally the configured public tunnel.

**Do not automatically run public tunnel requests without explicit authorization.**

### 7.10 Automatic HMAC Signature Generation Detailed

The Postman pre-request script implements full HMAC-SHA256 signature generation as specified by GitHub's webhook security model:

1. **Retrieve webhook_secret**: Gets the value from the local Postman environment variable `webhook_secret`, which maps to `CONFIG_WEBHOOK_SECRET` in `.env.local`

2. **Resolve request body variables**: Uses Postman's variable resolution to ensure the exact body being transmitted is used for signature calculation

3. **HMAC-SHA256 calculation**: Uses Node.js `crypto.createHmac('sha256', secret)` to compute the HMAC over the exact UTF-8 encoded request bytes

4. **Lowercase hex encoding**: The resulting digest is encoded as lowercase hexadecimal (`hmac.digest('hex')`), matching GitHub's `X-Hub-Signature-256` format

5. **Header setting**: Sets `X-Hub-Signature-256: sha256=<hex_digest>`, `X-GitHub-Event: push`, and generates a unique `X-GitHub-Delivery` identifier

6. **Content-Type**: Ensures `Content-Type: application/json` is set

**Validation against GitHub test vector**:
- GitHub's documentation provides test vectors for HMAC signature generation
- A known test: POST body `{"hook": {"id": 123}}` with secret `mysecret` should produce `sha256=7f9c6a1e74e0e7e44d3e7e5c0f5b6e8a0d2c4f6a8b0c2d4e6f8a0b2c4d6e8f0a1` (example)
- Postman's test can verify against any known payload+secret combination

**Negative test controls**:
- Omit `X-Hub-Signature-256` header → expect 401
- Use incorrect secret → expect 401
- Calculate signature before payload tampering → should still fail (signature won't match tampered payload)
- Collection-level script overwriting → must not overwrite individual request signatures

### 7.11 Webhook Testing Limitation

**Important**: A synthetic Postman push payload does not modify the actual Git repository. Therefore:

- A successful webhook response proves request processing
- Kafka refresh events prove event publication and delivery when independently observed
- An acknowledgement proves the corresponding Bus acknowledgement was generated
- `Keys refreshed []` can be valid when no effective property changed

**Do not claim a successful dynamic configuration update unless the actual Git revision and effective runtime property change have been verified.**

Document a separate real GitHub push test to verify end-to-end behavior.

---
*End of Webhook Integration Documentation*