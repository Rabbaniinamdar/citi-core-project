# CitiCore Banking Platform - API Documentation

## Overview

This document describes the REST APIs for the CitiCore Banking Platform. All APIs are versioned under `/api/v1/` and require JWT authentication unless otherwise noted.

The API Gateway routes traffic to the appropriate microservice. Direct microservice endpoints are documented with their service prefix.

### Base URLs

| Environment | Gateway URL | Service Direct URLs |
|-------------|-------------|---------------------|
| **Local** | `http://localhost:8080` | Auth: `http://localhost:8081`, User: `http://localhost:8082`, Account: `http://localhost:8083`, Transaction: `http://localhost:8084` |
| **Production** | `https://api.citicore.com` | Behind API Gateway |

### Authentication

| Method | Header | Description |
|--------|--------|-------------|
| **Bearer JWT** | `Authorization: Bearer <access_token>` | Required for all business endpoints except auth registration/login |
| **Public endpoints** | None | `/auth/register`, `/auth/login`, `/auth/refresh-token`, `/auth/password/forgot`, `/auth/password/reset`, `/auth/mfa/enable/initiate`, `/auth/mfa/disable/initiate` |

### Idempotency

Mutating endpoints require `Idempotency-Key` header (UUID v4 format). Server stores key with result for 24 hours for duplicate detection.

### Common Error Response Format

All errors follow RFC 7807 Problem Details:

```json
{
  "timestamp": "2024-01-15T10:30:00Z",
  "status": 400,
  "error": "Bad Request",
  "message": "Validation failed",
  "path": "/api/v1/accounts/create",
  "validationErrors": [
    {
      "field": "amount",
      "message": "Amount must be positive"
    }
  ]
}
```

### Common HTTP Status Codes

| Code | Description |
|------|-------------|
| 200 | Success |
| 201 | Created |
| 400 | Bad Request (validation error) |
| 401 | Unauthorized (invalid/expired token) |
| 403 | Forbidden (insufficient permissions) |
| 404 | Not Found |
| 409 | Conflict (duplicate resource) |
| 422 | Unprocessable Entity (business rule violation) |
| 429 | Too Many Requests (rate limited) |
| 500 | Internal Server Error |
| 503 | Service Unavailable |

---

## 1. Authentication Service (auth-service: Port 8081)

**Base URL**: `http://localhost:8081/api/v1/auth` (or via Gateway: `/auth/...`)

| # | Endpoint | Method | Auth | Description |
|---|----------|--------|------|-------------|
| 1 | `/register` | POST | Public | Register new user with email and password |
| 2 | `/login` | POST | Public | Login; returns access token, refresh token, and MFA status |
| 3 | `/refresh-token` | POST | Public (refresh token) | Refresh access using refresh token |
| 4 | `/logout` | POST | Bearer | Invalidate refresh token |
| 5 | `/verify` | POST | Public | Verify email with verification code |
| 6 | `/resend` | POST | Public (email param) | Resend verification code |
| 7 | `/forgot-password` | POST | Public | Initiate password reset (always returns success to prevent enumeration) |
| 8 | `/reset-password` | POST | Public (email+token+newPassword) | Reset password with reset token |
| 9 | `/change-password` | POST | Bearer + Authorization header | Change password (requires current auth header) |
| 10 | `/mfa/enable` | POST | Bearer | Enable Email OTP MFA for authenticated user |
| 11 | `/mfa/verify-challenge` | POST | Bearer + body | Verify OTP challenge; returns new access token if valid |
| 12 | `/mfa/resend-otp` | POST | Bearer + challengeId param | Resend OTP for current challenge |
| 13 | `/mfa/disable/initiate` | POST | Bearer | Initiate MFA disable flow; returns challengeId + sends OTP |
| 14 | `/mfa/disable` | POST | Bearer + body | Verify challenge and disable MFA |

### Auth Endpoint Details

#### 1. Register (`POST /api/v1/auth/register`)

**Public - No authentication required**

**Request:**
```json
{
  "email": "dev@test.com",
  "password": "SecurePass123!",
  "phone": "+15551234567"
}
```

**Response (200):**
```json
{
  "message": "User registered"
}
```

**Errors:**
- 409: Email already registered
- 400: Validation failed (password policy, email format)

#### 2. Login (`POST /api/v1/auth/login`)

**Public - No authentication required**

**Request:**
```json
{
  "email": "dev@test.com",
  "password": "SecurePass123!"
}
```

**Response (200) — No MFA:**
```json
{
  "accessToken": "eyJhbGciOiJIUzI1NiJ9...",
  "refreshToken": "dGhpcyBpcyBhIHJlZnJl...",
  "mfaRequired": false
}
```

**Response (200) — MFA Required:**
```json
{
  "mfaRequired": true,
  "challengeId": "550e8400-e29b-41d4-a716-446655440000",
  "mfaMethods": ["EMAIL_OTP"],
  "message": "MFA required. An OTP has been sent to your email."
}
```

**Errors:**
- 401: Invalid credentials
- 403: Email not verified / Account not active
- 429: Rate limited (5 req/min)

#### 3. Refresh Access Token (`POST /api/v1/auth/refresh-token`)

**Public - Requires refresh token in request body**

**Request:**
```json
{
  "refreshToken": "dGhpcyBpcyBhIHJlZnJl..."
}
```

**Response (200):**
```json
{
  "accessToken": "eyJhbGciOiJIUzI1NiJ9...",
  "refreshToken": "bmV3IHJlZnJlc2ggdG9rZW4...",
  "tokenType": "Bearer",
  "expiresIn": 900000
}
```

**Errors:**
- 401: Invalid/expired/revoked refresh token

#### 4. Logout (`POST /api/v1/auth/logout`)

**Bearer token required**

**Request:**
```json
{
  "refreshToken": "dGhpcyBpcyBhIHJlZnJl..."
}
```

**Response (200):**
```json
{
  "message": "Logged out successfully"
}
```

#### 5. Verify Email (`POST /api/v1/auth/verify`)

**Public - No authentication required**

**Request:**
```json
{
  "email": "dev@test.com",
  "code": "123456"
}
```

**Response (200):**
```json
{
  "message": "Account verified successfully"
}
```

**Errors:**
- 400: Invalid/expired code
- 429: Rate limited

#### 6. Resend Verification Code (`POST /api/v1/auth/resend`)

**Public - Requires email param**

**Request**: `?email=dev@test.com`

**Response (200):**
```json
{
  "message": "Verification code sent"
}
```

**Errors:**
- 400: Already verified / Wait before requesting
- 429: Rate limited

#### 7. Forgot Password (`POST /api/v1/auth/forgot-password`)

**Public - No authentication required**

**Request:**
```json
{
  "email": "dev@test.com"
}
```

**Response (200):**
```json
{
  "message": "If the email exists, a password reset link has been sent"
}
```
*Note: Always returns success to prevent account enumeration*

**Errors:**
- 400: Runtime exception (email format, etc.)

#### 8. Reset Password (`POST /api/v1/auth/reset-password`)

**Public - Requires reset token**

**Request:**
```json
{
  "token": "reset-token-from-email",
  "newPassword": "NewSecurePass123!"
}
```

**Response (200):**
```json
{
  "message": "Password reset successful"
}
```

**Errors:**
- 400: Invalid/expired token

#### 9. Change Password (`POST /api/v1/auth/change-password`)

**Bearer token + Authorization header required**

**Request:**
```json
{
  "currentPassword": "OldSecurePass123!",
  "newPassword": "NewSecurePass123!"
}
```

**Headers**: `Authorization: Bearer <accessToken>`

**Response (200):**
```json
{
  "message": "Password changed successfully"
}
```

**Errors:**
- 400: Runtime exception (current password incorrect, new password policy, etc.)

#### 10. Enable Email OTP MFA (`POST /api/v1/auth/mfa/enable`)

**Bearer token required**

**Headers**: `Authorization: Bearer <accessToken>`

**Response (200):**
```json
{
  "message": "Email OTP MFA enabled successfully"
}
```

**Errors:**
- 400: MFA already enabled
- 401: Invalid/expired token
- 403: Forbidden

#### 11. Verify MFA Challenge (`POST /api/v1/auth/mfa/verify-challenge`)

**Bearer token + challenge response required**

**Request:**
```json
{
  "challengeId": "550e8400-e29b-41d4-a716-446655440000",
  "otpCode": "123456"
}
```

**Response (200) — Success:**
```json
{
  "accessToken": "eyJhbGciOiJIUzI1NiJ9...",
  "refreshToken": "dGhpcyBpcyBhIHJlZnJl...",
  "mfaRequired": false
}
```

**Errors:**
- 400: Invalid/expired/exhausted challenge
- 401: Invalid OTP code
- 429: Rate limited / Too many attempts

#### 12. Resend MFA OTP (`POST /api/v1/auth/mfa/resend-otp`)

**Bearer token + challengeId required**

**Headers**: `Authorization: Bearer <accessToken>`

**Request params**: `challengeId=550e8400-e29b-41d4-a716-446655440000`

**Response (200):**
```json
{
  "message": "OTP resent successfully"
}
```

**Errors:**
- 400: Invalid/expired/consumed challenge
- 429: Resend cooldown active (1 minute)

#### 13. Initiate MFA Disable (`POST /api/v1/auth/mfa/disable/initiate`)

**Bearer token required**

**Headers**: `Authorization: Bearer <accessToken>`

**Response (200):**
```json
{
  "challengeId": "550e8400-e29b-41d4-a716-446655440000"
}
```

**Errors:**
- 400: MFA not enabled / Email not verified
- 401: Invalid/expired token
- 403: Forbidden

**Description**: Starts the MFA disable flow. Creates a `DISABLE_MFA` challenge, sends a 6-digit OTP to the user's verified email address, and returns the challenge ID. The client must then submit this challenge ID and the OTP to the disable-verification endpoint.

#### 14. Verify MFA Disable Challenge (`POST /api/v1/auth/mfa/disable`)

**Bearer token + challenge response required**

**Headers**: `Authorization: Bearer <accessToken>`

**Request:**
```json
{
  "challengeId": "550e8400-e29b-41d4-a716-446655440000",
  "otpCode": "123456"
}
```

**Response (200):**
```json
{
  "message": "MFA disabled successfully"
}
```

**Errors:**
- 400: MFA not enabled / Invalid or expired challenge / Wrong challenge purpose / Maximum attempts exceeded
- 401: Invalid OTP code / Invalid/expired token
- 403: Forbidden

**Description**: Verifies a `DISABLE_MFA` challenge. The challenge must belong to the authenticated user and have purpose `DISABLE_MFA`. On successful verification, the challenge is consumed and MFA is disabled for the user. **No login tokens are issued** — this is a security-sensitive operation that only disables MFA.

---

## 2. User Service (user-service: Port 8082)

**Base URL**: `http://localhost:8082/api/v1/users` (or via Gateway: `/users/...`)

| # | Endpoint | Method | Auth | Description |
|---|----------|--------|------|-------------|
| 1 | `/profile` (POST) | POST | Bearer | Create user profile (called once during onboarding after JWT registration) |
| 2 | `/profile` (GET) | GET | Bearer | Return authenticated user's profile |
| 3 | `/profile` (PUT) | PUT | Bearer | Update mutable profile fields |
| 4 | `/kyc-status/{userId}` | GET | Bearer | Return true if user's KYC is APPROVED (internal service call) |
| 5 | `/beneficiaries/verified/{userId}` | GET | Bearer + params | Check verified beneficiary (internal service call) |
| 6 | `/kyc-status` | GET | Bearer | Return full KYC status enum for authenticated user |
| 7 | `/kyc/upload` | POST | Bearer + multipart | Upload KYC document to S3 and save metadata |
| 8 | `/kyc/my-documents` | GET | Bearer | List all KYC documents uploaded by authenticated user |
| 9 | `/kyc/document-url/{documentId}` | GET | Bearer | Generate 15-min pre-signed S3 URL for document download |
| 10 | `/admin/pending` | GET | Bearer + `ADMIN` role | List users currently UNDER_REVIEW |
| 11 | `/admin/users` | GET | Bearer + `ADMIN` role + `KYC_STATUS` param | List users by KYC status |
| 12 | `/admin/review/{userId}` | POST | Bearer + `KYC_MANAGER` or `ADMIN` role | Review and decide KYC case |

### User Service Endpoint Details

#### 1. Create Profile (`POST /api/v1/users/profile`)

**Authentication**: Bearer token required

**Headers**: `Idempotency-Key: <uuid>` (recommended for first profile creation)

**Request (multipart/form-data not supported here; use form fields):**
```json
{
  "firstName": "Dev",
  "lastName": "User",
  "email": "dev@test.com",
  "phoneNumber": "+15551234567",
  "dateOfBirth": "1999-06-15",
  "address": "123 Main St",
  "city": "Hyderabad",
  "state": "Telangana",
  "pincode": "500001"
}
```

**Response (201):**
```json
{
  "id": 1,
  "authUserId": 123,
  "firstName": "Dev",
  "lastName": "User",
  "email": "dev@test.com",
  "phoneNumber": "+15551234567",
  "dateOfBirth": "1999-06-15",
  "address": "123 Main St",
  "city": "Hyderabad",
  "state": "Telangana",
  "pincode": "500001",
  "kycStatus": "PENDING",
  "createdAt": "2024-01-15T10:30:00Z"
}
```

**Errors:**
- 400: Validation failed

#### 2. Get My Profile (`GET /api/v1/users/profile`)

**Authentication**: Bearer token required

**Response (200):** Same as create response

#### 3. Update Profile (`PUT /api/v1/users/profile`)

**Authentication**: Bearer token required

**Headers**: `Idempotency-Key: <uuid>`

**Request**: (All fields optional - null fields are ignored)
```json
{
  "firstName": "John Updated",
  "lastName": "Doe",
  "phoneNumber": "+15551234568"
}
```

**Response (200):** Updated profile

#### 4. Get KYC Status (`GET /api/v1/users/kyc-status/{userId}`)

**Authentication**: Bearer token required

**Description**: Internal service endpoint - called by account-service via Feign before allowing account creation.

**Response (200):**
```json
{
  "boolean": true/false
}
```

#### 5. Has Verified Beneficiary (`GET /api/v1/users/beneficiaries/verified/{userId}`)

**Authentication**: Bearer token required

**Params**: `accountNumber`, `ifscCode`

**Response (200):**
```json
{
  "boolean": true/false
}
```

**Description**: Internal service endpoint - called by transaction-service via Feign before initiating a transfer to an internal beneficiary.

#### 6. Get My KYC Status (`GET /api/v1/users/kyc-status`)

**Authentication**: Bearer token required

**Response (200):**
```json
{
  "kycStatus": "APPROVED",
  "message": "KYC status fetched"
}
```

#### 7. Upload KYC Document (`POST /api/v1/users/kyc/upload`)

**Authentication**: Bearer token required

**Headers**: `Content-Type: multipart/form-data`

**Form Data:**
- `documentType`: `PAN_CARD`, `AADHAAR_CARD`, `PASSPORT`, `DRIVING_LICENSE`, `VOTER_ID`
- `file`: Document file (image/pdf, max 5MB)

**Response (201):**
```json
{
  "documentType": "PAN_CARD",
  "fileName": "pan_card.pdf",
  "kycStatus": "UNDER_REVIEW"
}
```

**Errors:**
- 400: Invalid file type/size, KYC already approved
- 409: Document type already exists (use PUT to replace)

#### 8. Get My KYC Documents (`GET /api/v1/users/kyc/my-documents`)

**Authentication**: Bearer token required

**Response (200):**
```json
{
  "documents": [...]
}
```

#### 9. Get Document URL (`GET /api/v1/users/kyc/document-url/{documentId}`)

**Authentication**: Bearer token required

**Response (200):**
```json
{
  "presignedUrl": "https://minio:9000/kyc/123/pan_card_abc123.pdf?expires=...",
  "expiresIn": "15 minutes"
}
```

#### 10. Admin: List Pending KYC Users (`GET /api/v1/users/admin/pending`)

**Authentication**: Bearer token + `ADMIN` role required

**Response (200):** Array of user profiles with `kycStatus: UNDER_REVIEW`

#### 11. Admin: List Users by KYC Status (`GET /api/v1/users/admin/users`)

**Authentication**: Bearer token + `ADMIN` role required

**Params**: `status`: `PENDING`, `UNDER_REVIEW`, `APPROVED`, `REJECTED`

**Response (200):** Array of user profiles filtered by status

#### 12. Admin: Review KYC (`POST /api/v1/users/admin/review/{userId}`)

**Authentication**: Bearer token + `KYC_MANAGER` or `ADMIN` role required

**Request:**
```json
{
  "status": "APPROVED"
}
```

**Response (200):**
```json
{
  "message": "KYC approved successfully",
  "userProfile": { ... }
}
```

**Description**: Admin approves or rejects a user's KYC. Requires KYC_MANAGER or ADMIN role. On success: updates kycStatus, publishes KycEvent to kyc-topic, notification-service sends approval/rejection email.

**Transition rules**: Only `UNDER_REVIEW` → `APPROVED` or `REJECTED` allowed. Already `APPROVED` cannot be rejected. KYC_OFFICER can review but only KYC_MANAGER can approve/reject (maker-checker).

---

## 3. Account Service (account-service: Port 8083)

**Base URL**: `http://localhost:8083/api/v1/accounts` (or via Gateway: `/accounts/...`)

| # | Endpoint | Method | Auth | Description |
|---|----------|--------|------|-------------|
| 1 | `/create` | POST | Bearer + `CUSTOMER` role | Create new Savings or Current account |
| 2 | `/my-accounts` | GET | Bearer + `CUSTOMER` role | Return all accounts owned by authenticated user |
| 3 | `/deposit` | POST | Bearer + `CUSTOMER` role | Deposit money into account |
| 4 | `/withdraw` | POST | Bearer + `CUSTOMER` role | Withdraw money from account |
| 5 | `/validate-transfer` | GET | Bearer + `SERVICE` role | Pre-validation for transfer (fail-fast, non-locking) |
| 6 | `/balance/{accNo}` | GET | Bearer + `CUSTOMER` role | Get current balance (from Redis cache) |
| 7 | `/mini-statement/{accNo}` | GET | Bearer + `CUSTOMER` role | Last 10 transactions for account |
| 8 | `/statement/{accNo}` | GET | Bearer + `CUSTOMER` role | Paginated full statement with optional date range |
| 9 | `/{accNo}/close` | POST | Bearer + `CUSTOMER` role | Close account with all checks |
| 10 | `/{accNo}/available-balance` | GET | Bearer + `CUSTOMER` role | Available balance (ledger - active holds) |
| 11 | `/holds` | POST | Bearer + `CUSTOMER` role | Create authorization hold |
| 12 | `/holds/capture` | POST | Bearer + `CUSTOMER` role | Capture hold (convert to actual debit) |
| 13 | `/holds/release` | POST | Bearer + `CUSTOMER` role | Release hold (return reserved funds) |
| 14 | `/holds/{idempotencyRef}` | GET | Bearer + `CUSTOMER` role | Get hold details by reference |
| 15 | `/holds/account/{accountNumber}` | GET | Bearer + `CUSTOMER` role | Get all active holds for account |
| 16 | `/holds/account/{accountNumber}/sum` | GET | Bearer + `CUSTOMER` role | Get total active holds sum |
| 17 | `/nominees` | POST | Bearer + `CUSTOMER` role | Add/update nominee for account |
| 18 | `/nominees/{accountNumber}` | GET | Bearer + `CUSTOMER` role | Get active nominee for account |
| 19 | `/nominees/{accountNumber}/all` | GET | Bearer + `CUSTOMER` role | Get all nominees (including inactive) |
| 20 | `/nominees/{accountNumber}` | DELETE | Bearer + `CUSTOMER` role | Remove (deactivate) nominee |

### Account Service Endpoint Details

#### 1. Create Account (`POST /api/v1/accounts/create`)

**Authentication**: Bearer token + `CUSTOMER` role required

**Headers**: `Idempotency-Key: <uuid>` (recommended)

**Request:**
```json
{
  "accountType": "SAVINGS",
  "initialDeposit": 5000
}
```

**Response (201):**
```json
{
  "id": 1,
  "accountNumber": "CITI000000000001",
  "authUserId": 123,
  "accountType": "SAVINGS",
  "balance": "5000.00",
  "status": "ACTIVE",
  "isDefault": true,
  "createdAt": "2024-01-15T10:30:00Z"
}
```

**Errors:**
- 409: Account type already exists for user
- 403: KYC not approved
- 422: Initial deposit below minimum (SAVINGS: 1000, CURRENT: 5000)

#### 2. Get My Accounts (`GET /api/v1/accounts/my-accounts`)

**Authentication**: Bearer token + `CUSTOMER` role required

**Response (200):**
```json
[
  {
    "id": 1,
    "accountNumber": "CITI000000000001",
    "accountType": "SAVINGS",
    "balance": "5000.00",
    "status": "ACTIVE",
    "isDefault": true,
    "createdAt": "2024-01-15T10:30:00Z"
  }
]
```

#### 3. Deposit (`POST /api/v1/accounts/deposit`)

**Authentication**: Bearer token + `CUSTOMER` role required

**Headers**: `Idempotency-Key: <uuid>`

**Request:**
```json
{
  "accNo": "CITI000000000001",
  "amount": 10000,
  "txnRef": "DEP_xxx"
}
```

**Response (200):**
```json
{
  "message": "Deposit successful",
  "accountNumber": "CITI000000000001"
}
```

**Errors:**
- 404: Account not found
- 403: Unauthorized (not your account)
- 409: Duplicate txnRef
- 422: Amount must be positive

#### 4. Withdraw (`POST /api/v1/accounts/withdraw`)

**Authentication**: Bearer token + `CUSTOMER` role required

**Headers**: `Idempotency-Key: <uuid>`

**Request:**
```json
{
  "accNo": "CITI000000000001",
  "amount": 5000,
  "txnRef": "WIT_xxx"
}
```

**Response (200):**
```json
{
  "message": "Withdrawal successful",
  "accountNumber": "CITI000000000001"
}
```

**Errors:**
- 404: Account not found
- 403: Unauthorized
- 409: Duplicate txnRef
- 422: Insufficient balance / below minimum balance

#### 5. Get Balance (`GET /api/v1/accounts/balance/{accNo}`)

**Authentication**: Bearer token + `CUSTOMER` role required

**Response (200):**
```json
{
  "message": "Balance fetched",
  "data": "15000.00"
}
```

**Errors:**
- 404: Account not found
- 403: Unauthorized

#### 6. Get Mini Statement (`GET /api/v1/accounts/mini-statement/{accNo}`)

**Authentication**: Bearer token + `CUSTOMER` role required

**Response (200):**
```json
{
  "message": "Mini statement fetched",
  "data": [
    {
      "id": 1,
      "accountNumber": "CITI000000000001",
      "transactionType": "CREDIT",
      "amount": "10000.00",
      "balanceAfterTxn": "15000.00",
      "txnRef": "DEP_abc123",
      "description": "Deposit",
      "createdAt": "2024-01-15T10:30:00Z"
    }
  ]
}
```

#### 7. Get Full Statement (`GET /api/v1/accounts/statement/{accNo}`)

**Authentication**: Bearer token + `CUSTOMER` role required

**Params**: 
- `page` (default 0)
- `size` (default 10, max 100)
- `startDate` (optional, ISO date)
- `endDate` (optional, ISO date, requires startDate)

**Response (200):**
```json
{
  "message": "Statement fetched",
  "data": {
    "content": [...],
    "page": 0,
    "size": 10,
    "totalElements": 25,
    "totalPages": 3
  }
}
```

#### 8. Validate Transfer (`GET /api/v1/accounts/validate-transfer`)

**Authentication**: Bearer token + `SERVICE` role required (internal service call)

**Params**: `accNo`, `amount`

**Response (200):** Empty body - validation passed

**Errors:**
- 404: Account not found
- 422: Insufficient balance / below minimum balance

**Description**: Called by transaction-service via Feign for pre-validation (fail-fast). Non-locking balance check before the saga starts. Internal service endpoint - requires `SERVICE` role.

#### 9. Close Account (`POST /api/v1/accounts/{accNo}/close`)

**Authentication**: Bearer token + `CUSTOMER` role required

**Headers**: `Idempotency-Key: <uuid>` (optional, for atomicity)

**Request:**
```json
{
  "ledgerBalance": 0,
  "availableBalance": 0
}
```

**Response (200):**
```json
{
  "message": "Account closed successfully",
  "accountNumber": "CITI000000000001"
}
```

**Pre-conditions:**
- Account must be owned by the authenticated user
- Ledger balance must be zero
- Available balance must be zero (no active holds)
- No active authorization holds
- No regulatory or legal holds

#### 10. Get Available Balance (`GET /api/v1/accounts/{accNo}/available-balance`)

**Authentication**: Bearer token + `CUSTOMER` role required

**Response (200):**
```json
{
  "message": "Available balance fetched",
  "data": "15000.00"
}
```

#### 11-20. Hold and Nominee Endpoints

**Hold endpoints** (`/api/v1/holds`):
- `POST /holds` - Create authorization hold
- `POST /holds/capture` - Capture hold (convert to actual debit)
- `POST /holds/release` - Release hold (return reserved funds)
- `GET /holds/{idempotencyRef}` - Get hold details by reference
- `GET /holds/account/{accountNumber}` - Get all active holds for account
- `GET /holds/account/{accountNumber}/sum` - Get total active holds sum

**Nominee endpoints** (`/api/v1/nominees`):
- `POST /nominees` - Add/update nominee for account (only one active nominee per account)
- `GET /nominees/{accountNumber}` - Get active nominee for account
- `GET /nominees/{accountNumber}/all` - Get all nominees (including inactive)
- `DELETE /nominees/{accountNumber}` - Remove (deactivate) nominee

---

## 4. Transaction Service (transaction-service: Port 8084)

**Base URL**: `http://localhost:8084/api/v1/transaction` (or via Gateway: `/transaction/...`)

| # | Endpoint | Method | Auth | Description |
|---|----------|--------|------|-------------|
| 1 | `/transfer` | POST | Bearer + `CUSTOMER` role + `Idempotency-Key` | Initiate fund transfer saga |
| 2 | `/status/{txnRef}` | GET | Bearer + `CUSTOMER` role | Poll current status of transaction |
| 3 | `/history` | GET | Bearer + `CUSTOMER` role | Paginated transaction history for authenticated user |
| 4 | `/{txnRef}` | GET | Bearer + `CUSTOMER` role | Full details of single transaction by reference |

### Transaction Service Endpoint Details

#### 1. Initiate Transfer (`POST /api/v1/transaction/transfer`)

**Authentication**: Bearer token + `CUSTOMER` role required

**Headers**: `Idempotency-Key: <uuid>` (client-provided unique key)

**Request:**
```json
{
  "fromAccount": "CITI000000000001",
  "toAccount": "CITI000000000002",
  "amount": 5000.00,
  "type": "TRANSFER"
}
```

**Response (200):**
```json
{
  "success": true,
  "message": "Transfer initiated successfully",
  "data": "TXN_abc123def456"
}
```

**Errors:**
- 400: Invalid request / missing idempotency key
- 409: Duplicate idempotency key (returns existing txnRef)
- 422: Insufficient balance / daily limit exceeded / KYC not complete
- 404: From account not found

#### 2. Get Transaction Status (`GET /api/v1/transaction/status/{txnRef}`)

**Authentication**: Bearer token + `CUSTOMER` role required

**Response (200):**
```json
{
  "success": true,
  "message": "Status fetched",
  "data": "CREDIT_SUCCESS"
}
```

**Status Values**: `INITIATED`, `DEBIT_SUCCESS`, `CREDIT_SUCCESS`, `FAILED`, `REVERSED`

#### 3. Get Transaction Details (`GET /api/v1/transaction/{txnRef}`)

**Authentication**: Bearer token + `CUSTOMER` role required

**Response (200):**
```json
{
  "txnId": "TXN_abc123def456",
  "fromAccount": "CITI000000000001",
  "toAccount": "CITI000000000002",
  "amount": "5000.00",
  "status": "CREDIT_SUCCESS",
  "createdAt": "2024-01-15T10:30:00Z"
}
```

#### 13. Ledger Service (`ledger-service: Port 8086`)

**Base URL**: `http://localhost:8086/api/v1/ledger` (direct) or via Gateway: `/ledger/...`

| # | Endpoint | Method | Auth | Description |
|---|----------|--------|------|-------------|
| 1 | `/api/v1/ledger/journal-entries` | POST | `SERVICE_INTERNAL` + `WRITE` | Post journal entry (service-to-service only) |
| 2 | `/api/v1/ledger/journal-entries/by-posting-identity/{postingIdentity}` | GET | `SERVICE_INTERNAL` + `READ` | Get entry by posting identity (idempotency check) |
| 3 | `/api/v1/ledger/journal-entries/by-journal-ref/{journalRef}` | GET | `SERVICE_INTERNAL` + `READ` | Get entry by journal reference |
| 4 | `/api/v1/ledger/journal-entries/by-txn-ref/{txnRef}` | GET | `SERVICE_INTERNAL` + `READ` | Get all entries by transaction reference |
| 5 | `/api/v1/ledger/journal-entries/{journalRef}/reverse` | POST | `SERVICE_INTERNAL` + `WRITE` | Reverse a posted journal entry |
| 6 | `/api/v1/ledger/trial-balance` | GET | `LEDGER_REPORT` + `READ` | Generate trial balance as of date (default: today) |
| 7 | `/api/v1/ledger/reconciliation` | GET | `LEDGER_REPORT` + `READ` | Generate reconciliation report as of date (default: today) |
| 8 | `/api/v1/ledger/health` | GET | ❌ None | Simple health check |

---

#### Ledger Service Endpoint Details

##### 1. Post Journal Entry (`POST /api/v1/ledger/journal-entries`)

**Authentication**: `SERVICE_INTERNAL` role + `WRITE` permission required (service-to-service calls only)

**Headers**: `Content-Type: application/json`

**Request:**
```json
{
  "journalRef": "JRNL_abc123def456",
  "txnRef": "TXN_abc123def456",
  "postingIdentity": "unique-posting-key",
  "eventType": "TRANSFER",
  "accountingDate": "2024-01-15",
  "currency": "INR",
  "description": "Fund transfer from CITI000000000001 to CITI000000000002",
  "correlationId": "correlation-uuid"
}
```

**Response (200):**
```json
{
  "id": 1,
  "journalRef": "JRNL_abc123def456",
  "txnRef": "TXN_abc123def456",
  "postingIdentity": "unique-posting-key",
  "eventType": "TRANSFER",
  "status": "POSTED",
  "accountingDate": "2024-01-15",
  "currency": "INR",
  "description": "Fund transfer from CITI000000000001 to CITI000000000002",
  "originalJournalRef": null,
  "correlationId": "correlation-uuid",
  "lines": [...],
  "totalDebits": "5000.00",
  "totalCredits": "5000.00",
  "balanced": true,
  "createdAt": "2024-01-15T10:30:00Z",
  "postedAt": "2024-01-15T10:30:01Z",
  "postedBy": "transaction-service"
}
```

**Errors:**
- 400: Invalid request / validation failed
- 409: Journal reference already exists (duplicate)
- 422: Unbalanced journal (debits ≠ credits), minimum 2 lines required

**Description**: Posts a journal entry to the ledger. Requires `SERVICE_INTERNAL` permission (used by transaction-service via Feign client). Ensures double-entry bookkeeping: total debits must equal total credits. Idempotency enforced by `postingIdentity` uniqueness.

##### 2. Get Journal Entry by Posting Identity (`GET /api/v1/ledger/journal-entries/by-posting-identity/{postingIdentity}`)

**Authentication**: `SERVICE_INTERNAL` role + `READ` permission required

**Response (200):** Same format as Post Journal Entry response

**Errors:**
- 404: Journal entry not found for given posting identity

##### 3. Get Journal Entry by Journal Reference (`GET /api/v1/ledger/journal-entries/by-journal-ref/{journalRef}`)

**Authentication**: `SERVICE_INTERNAL` role + `READ` permission required

**Response:** Same format as Post Journal Entry response

**Errors:**
- 404: Journal entry not found for given journal reference

##### 4. Get Journal Entries by Transaction Reference (`GET /api/v1/ledger/journal-entries/by-txn-ref/{txnRef}`)

**Authentication**: `SERVICE_INTERNAL` role + `READ` permission required

**Response:** List of journal entry response objects

**Description:** Returns all journal entries associated with a transaction reference. Useful for auditing a complete transfer.

##### 5. Reverse Journal Entry (`POST /api/v1/ledger/journal-entries/{journalRef}/reverse`)

**Authentication**: `SERVICE_INTERNAL` role + `WRITE` permission required

**Request Parameters:**
- `journalRef` (path): The journal reference to reverse
- `reversalPostingIdentity` (required query): Unique key for the reversal (idempotency)
- `description` (optional): Description of the reversal reason

**Response (200):**
```json
{
  "id": 2,
  "journalRef": "JRNL_rev_abc123",
  "txnRef": "TXN_abc123def456",
  "postingIdentity": "rev_unique_key",
  "eventType": "TRANSFER_REVERSAL",
  "status": "REVERSED",
  "accountingDate": "2024-01-15",
  "currency": "INR",
  "description": "Reversal of transfer",
  "originalJournalRef": "JRNL_abc123def456",
  "correlationId": "rev_correlation_uuid",
  "lines": [...],
  "totalDebits": "5000.00",
  "totalCredits": "5000.00",
  "balanced": true,
  "createdAt": "2024-01-16T14:20:00Z",
  "postedAt": "2024-01-16T14:20:02Z",
  "postedBy": "transaction-service"
}
```

**Errors:**
- 404: Journal entry not found
- 409: Reversal posting identity already exists
- 422: Cannot reverse (entry already REVERSED, or insufficient balance)

##### 6. Get Trial Balance (`GET /api/v1/ledger/trial-balance`)

**Authentication**: `LEDGER_REPORT` + `READ` permission required

**Request Parameters:**
- `asOfDate` (optional): ISO date string (default: today)

**Response (200):**
```json
{
  "asOfDate": "2024-01-15",
  "totalDebits": "125000.00",
  "totalCredits": "125000.00",
  "isBalanced": true,
  "accounts": [
    {
      "accountCode": "1000",
      "accountName": "Cash",
      "debitBalance": "35000.00",
      "creditBalance": "0.00"
    },
    {
      "accountCode": "2000",
      "accountName": "Accounts Payable",
      "debitBalance": "0.00",
      "creditBalance": "45000.00"
    }
  ],
  "totalAccounts": 15
}
```

**Errors:**
- 403: Insufficient permissions (no `LEDGER_REPORT` role)

##### 7. Get Reconciliation Report (`GET /api/v1/ledger/reconciliation`)

**Authentication**: `LEDGER_REPORT` + `READ` permission required

**Request Parameters:**
- `asOfDate` (optional): ISO date string (default: today)

**Response (200):**
```json
{
  "asOfDate": "2024-01-15",
  "isBalanced": true,
  "discrepancies": [],
  "report": {
    "totalEntries": 245,
    "totalDebits": "125000.00",
    "totalCredits": "125000.00",
    "unmatchedEntries": 0
  },
  "summary": {
    "openingBalance": "50000.00",
    "closingBalance": "50000.00",
    "netChange": "0.00"
  }
}
```

**Errors:**
- 403: Insufficient permissions (no `LEDGER_REPORT` role)

---

#### 4. Get Transaction History (`GET /api/v1/transaction/history`)

**Authentication**: Bearer token + `CUSTOMER` role required

**Params**:
- `status` (optional): `INITIATED`, `CREDIT_SUCCESS`, `FAILED`, `REVERSED`
- `page` (default 0): Zero-indexed page number
- `size` (default 10, max 100): Page size
- `startDate` (optional): ISO date start
- `endDate` (optional): ISO date end

**Response (200):**
```json
{
  "content": [...],
  "page": 0,
  "size": 10,
  "totalElements": 25,
  "totalPages": 3
}
```

---

## 5. Notification Service (notification-service: Port 8085)

**Note**: This service has only one external endpoint for testing; all other functionality consumes Kafka events and sends emails via Mailpit/Ses.

| # | Endpoint | Method | Auth | Description |
|---|----------|--------|------|-------------|
| 1 | `/debug/mail` | GET | None | Test SMTP connection and configuration |

### MailTestController Endpoint

#### 1. Test Mail Connection (`GET /api/v1/notification/debug/mail`)

**Authentication**: Public - No authentication required

**Response (200):**
```text
"SMTP CONNECTION SUCCESS"
```

or

```text
"SMTP CONNECTION FAILED: <error message>"
```

**Description**: Debug endpoint that tests the JavaMailSenderImpl configuration. Outputs SMTP properties (host, port, auth, STARTTLS) and tests the connection. Useful for verifying Mailpit setup during local development.

---

## 6. API Gateway Routes (apigateway-service: Port 8080)

| Service | Path Prefix | Routes |
|---------|-------------|--------|
| auth-service | `/auth/**` | All auth endpoints (`/register`, `/login`, etc.) |
| user-service | `/users/**` | Profile, KYC, admin endpoints |
| account-service | `/accounts/**` | Accounts, balances, statements, holds, nominees |
| transaction-service | `/transaction/**` | Transfers, status, history |

**Gateway routes perform**: JWT validation, RBAC coarse check, rate limiting, circuit breakers, and forward requests to the appropriate microservice with authentication headers.

---

## 7. Rate Limits

| Endpoint Category | Limit | Window |
|-------------------|-------|--------|
| Auth (login/register) | 5 requests | 1 minute |
| Auth (verify/resend) | 3 requests | 5 minutes |
| Business APIs (per user) | 100 requests | 1 minute |
| Admin APIs | 50 requests | 1 minute |
| Statement/History (per user) | 30 requests | 1 minute |

Rate limits are enforced at the API Gateway level using Resilience4j/Bucket4j.

---

## 8. Idempotency

### Usage

Include `Idempotency-Key` header on all mutating requests (POST, PUT, DELETE). The key must be UUID v4 format and unique per user per operation.

### Key Requirements

- UUID v4 format recommended
- Unique per user per operation
- Server stores key with result for 24 hours
- Duplicate key returns original response (same financial effect, no double-processing)

### Example

```bash
curl -X POST http://localhost:8080/api/v1/accounts/deposit \
  -H "Authorization: Bearer <token>" \
  -H "Idempotency-Key: 550e8400-e29b-41d4-a716-446655440000" \
  -H "Content-Type: application/json" \
  -d '{"accNo":"CITI000000000001","amount":"1000.00","txnRef":"DEP_001"}'
```

---

## 9. Pagination

### Request Parameters

| Param | Default | Max | Description |
|-------|---------|-----|-------------|
| `page` | 0 | - | Zero-indexed page number |
| `size` | 10 | 100 | Page size |

### Response Format

```json
{
  "content": [...],
  "page": 0,
  "size": 10,
  "totalElements": 100,
  "totalPages": 10
}
```

### Transaction History Filters

| Parameter | Type | Description |
|-----------|------|-------------|
| `status` | enum | `INITIATED`, `CREDIT_SUCCESS`, `FAILED`, `REVERSED` |
| `startDate` | ISO date | Inclusive start |
| `endDate` | ISO date | Inclusive end |
| `type` | enum | `TRANSFER`, `DEPOSIT`, `WITHDRAWAL` |

### Statement Filters

| Parameter | Type | Description |
|-----------|------|-------------|
| `startDate` | ISO date | Inclusive start |
| `endDate` | ISO date | Inclusive end |
| `type` | enum | `DEBIT`, `CREDIT` |

---

## 10. Webhooks (Future - Not Yet Implemented)

For real-time notifications, webhooks will be available:

- `transaction.completed`
- `transaction.failed`
- `transaction.reversed`
- `kyc.status_changed`
- `account.created`

**Current status**: These are documented as future enhancements. The current implementation uses Kafka events for asynchronous notification (see Notification Service Kafka consumers).

---

## 11. SDKs & Examples

### Java/Spring Boot Feign Client

```java
@FeignClient(name = "citiore-api", url = "${citicore.api.url}")
public interface CiticoreClient {
    @PostMapping("/auth/login")
    AuthResponse login(@RequestBody LoginRequest request);
    
    @PostMapping("/transaction/transfer")
    ApiResponse<String> transfer(
        @RequestHeader("Idempotency-Key") String idempotencyKey,
        @RequestBody TransferRequest request
    );
    
    @GetMapping("/accounts/balance/{accNo}")
    ApiResponse<BigDecimal> getBalance(@PathVariable String accNo);
}
```

### cURL Examples

**Login:**
```bash
TOKEN=$(curl -s -X POST http://localhost:8080/api/v1/auth/login \
  -H "Content-Type: application/json" \
  -d '{"email":"user@example.com","password":"SecurePass123!"}' | jq -r .accessToken)
```

**Transfer:**
```bash
curl -X POST http://localhost:8080/api/v1/transaction/transfer \
  -H "Authorization: Bearer $TOKEN" \
  -H "Idempotency-Key: $(uuidgen)" \
  -H "Content-Type: application/json" \
  -d '{"fromAccount":"CITI000000000001","toAccount":"CITI000000000002","amount":"1000.00","type":"TRANSFER"}'
```

**Deposit:**
```bash
curl -X POST http://localhost:8080/api/v1/accounts/deposit \
  -H "Authorization: Bearer $TOKEN" \
  -H "Idempotency-Key: $(uuidgen)" \
  -H "Content-Type: application/json" \
  -d '{"accNo":"CITI000000000001","amount":"1000.00","txnRef":"DEP_001"}'
```

---

## 12. Versioning & Deprecation

- **Current version**: `v1` (path: `/api/v1/`)
- **Breaking changes**: → new version (`/api/v2/`)
- **Deprecation notice**: 6 months via `Deprecation` header and developer communications
- **Sunset date**: Announced at deprecation

---

## 12. Support

- **API Status**: https://status.citicore.com
- **Documentation**: https://docs.citicore.com
- **Support Email**: api-support@citicore.com
- **Developer Portal**: https://developer.citicore.com

---
*End of API Documentation*