# CitiCore Chart of Accounts (COA)

## Overview

This document defines the Chart of Accounts for the CitiCore Banking Platform's double-entry general ledger. The COA follows standard banking accounting structure with five primary categories and supports the currently implemented banking operations.

**Status:** Approved for Sprint 2 Implementation
**Reference:** DEC-007, ADR-007
**Currency:** INR (Indian Rupee)

---

## 1. Accounting Categories and Normal Balances

| Category | Code Range | Normal Balance | Description |
|----------|------------|----------------|-------------|
| **ASSET** | 1000–1999 | DEBIT | Resources owned by the bank |
| **LIABILITY** | 2000–2999 | CREDIT | Obligations owed by the bank |
| **EQUITY** | 3000–3999 | CREDIT | Residual interest in assets after liabilities |
| **INCOME** | 4000–4999 | CREDIT | Revenue earned by the bank |
| **EXPENSE** | 5000–5999 | DEBIT | Costs incurred by the bank |

---

## 2. Ledger Accounts

### 2.1 Asset Accounts (1xxx)

| Code | Name | Parent | Normal Balance | Posting Eligible | Active | Purpose | Related Operation |
|------|------|--------|----------------|------------------|--------|---------|-------------------|
| 1000 | Cash & Cash Equivalents | — | DEBIT | ✅ | ✅ | Physical cash, ATM cash, vault cash | Customer deposits/withdrawals (cash) |
| 1100 | Central Bank Deposits | — | DEBIT | ✅ | ✅ | RBI reserve accounts, settlement balances | Interbank settlement |
| 1200 | Loans & Advances | — | DEBIT | ✅ | ✅ | Loan assets (future use) | Loan disbursement (not yet implemented) |
| 1300 | Investments | — | DEBIT | ✅ | ❌ | Treasury investments (future use) | — |
| 1900 | Suspense Asset | — | DEBIT | ✅ | ✅ | Temporary holding for unresolved debits | Failed transfers, investigation |

### 2.2 Liability Accounts (2xxx)

| Code | Name | Parent | Normal Balance | Posting Eligible | Active | Purpose | Related Operation |
|------|------|--------|----------------|------------------|--------|---------|-------------------|
| 2000 | Customer Deposits (Control) | — | CREDIT | ❌ | ✅ | **Control account** — sum of all customer sub-ledgers | All customer deposit activity |
| 2000-{accNo} | Customer Deposit — {accNo} | 2000 | CREDIT | ✅ | ✅ | **Sub-ledger** — individual customer deposit liability | Account creation, deposits, withdrawals, transfers |
| 2100 | Interbank Borrowings | — | CREDIT | ✅ | ❌ | Borrowings from other banks (future) | — |
| 2200 | Other Liabilities | — | CREDIT | ✅ | ❌ | Accrued expenses, provisions (future) | — |
| 2900 | Internal Transfer Clearing | — | CREDIT | ✅ | ✅ | **Clearing account** for async saga transfers | Internal fund transfer debit/credit stages |

### 2.3 Equity Accounts (3xxx)

| Code | Name | Parent | Normal Balance | Posting Eligible | Active | Purpose | Related Operation |
|------|------|--------|----------------|------------------|--------|---------|-------------------|
| 3000 | Share Capital | — | CREDIT | ✅ | ✅ | Issued share capital | Bank capitalization |
| 3100 | Reserves | — | CREDIT | ✅ | ❌ | Statutory reserves (future) | — |
| 3200 | Retained Earnings | — | CREDIT | ✅ | ❌ | Accumulated profits (future) | — |
| 3900 | Opening Balance Equity | — | CREDIT | ✅ | ✅ | **One-time** account for initial balance migration | Historical data migration |

### 2.4 Income Accounts (4xxx)

| Code | Name | Parent | Normal Balance | Posting Eligible | Active | Purpose | Related Operation |
|------|------|--------|----------------|------------------|--------|---------|-------------------|
| 4000 | Interest Income | — | CREDIT | ✅ | ❌ | Interest earned on loans (future) | — |
| 4100 | Fee Income | — | CREDIT | ✅ | ❌ | Account fees, transaction fees (future) | — |
| 4200 | Other Income | — | CREDIT | ✅ | ❌ | Miscellaneous income (future) | — |

### 2.5 Expense Accounts (5xxx)

| Code | Name | Parent | Normal Balance | Posting Eligible | Active | Purpose | Related Operation |
|------|------|--------|----------------|------------------|--------|---------|-------------------|
| 5000 | Interest Expense | — | DEBIT | ✅ | ❌ | Interest paid on deposits (future) | — |
| 5100 | Operating Expenses | — | DEBIT | ✅ | ❌ | General operating costs (future) | — |
| 5200 | Provisions | — | DEBIT | ✅ | ❌ | Loan loss provisions (future) | — |

---

## 3. Customer Sub-Ledger Structure

### Design Decision: Control Account with Sub-Ledgers

**Customer deposit liabilities are represented as sub-ledger accounts linked to a general ledger control account (2000).**

| Aspect | Implementation |
|--------|----------------|
| **Control Account** | `2000` — Customer Deposits (Control) — not directly postable |
| **Sub-Ledger Pattern** | `2000-{accountNumber}` — e.g., `2000-CITI123456789012` |
| **Posting** | All customer-facing transactions post to sub-ledger accounts |
| **Reconciliation** | Daily job verifies: `SUM(2000-{*}) = 2000 (control)` |
| **Account Creation** | Creates sub-ledger account `2000-{accNo}` with zero balance |
| **Initial Funding** | First deposit posts to sub-ledger and control account |

### Why Not Individual GL Accounts Per Customer?

| Approach | Pros | Cons | Decision |
|----------|------|------|----------|
| **Sub-ledger under control account** | Scalable, clean GL, standard banking practice, easy reconciliation | Requires sub-ledger maintenance | ✅ **Selected** |
| **Individual GL accounts** | Simple to understand | GL grows unbounded, violates COA structure, reconciliation complex | ❌ Rejected |

---

## 4. Accounting Posting Matrix

### Currently Supported Operations

| # | Business Event | Debit Account | Credit Account | Amount | Transaction Ref | Posting Identity | Balance Effect | Failure/Reversal |
|---|----------------|---------------|----------------|--------|-----------------|------------------|----------------|------------------|
| **1** | **Account Creation (Zero Balance)** | — | — | 0 | `ACC_OPEN_{uuid}` | `ACC_OPEN_{accNo}` | Creates sub-ledger `2000-{accNo}` with 0 balance; no journal entry | N/A |
| **2** | **Initial Account Funding (Cash Deposit)** | 1000 Cash | 2000-{accNo} Cust Deposits | Funding amount | `ACC_OPEN_{uuid}` | `ACC_OPEN_{accNo}_FUND` | Asset ↑, Liability ↑ | Reversal: opposite entries |
| **3** | **Verified Customer Deposit (Cash)** | 1000 Cash | 2000-{accNo} Cust Deposits | Deposit amount | `DEP_{txnRef}` | `DEP_{txnRef}` | Asset ↑, Liability ↑ | Reversal: withdrawal posting |
| **4** | **Customer Withdrawal (Cash)** | 2000-{accNo} Cust Deposits | 1000 Cash | Withdrawal amount | `WDR_{txnRef}` | `WDR_{txnRef}` | Liability ↓, Asset ↓ | Reversal: deposit posting |
| **5** | **Internal Transfer — Debit Stage (Saga Step 1)** | 2000-{fromAcc} Cust Deposits | 2900 Transfer Clearing | Transfer amount | `TXN_{txnRef}_DEBIT` | `TXN_{txnRef}_DEBIT` | Source liability ↓, Clearing ↑ | Compensation: reverse to source |
| **6** | **Internal Transfer — Credit Stage (Saga Step 2)** | 2900 Transfer Clearing | 2000-{toAcc} Cust Deposits | Transfer amount | `TXN_{txnRef}_CREDIT` | `TXN_{txnRef}_CREDIT` | Clearing ↓, Dest liability ↑ | Failure → triggers reversal |
| **7** | **Transfer Compensation (Reversal)** | 2900 Transfer Clearing | 2000-{fromAcc} Cust Deposits | Transfer amount | `TXN_{txnRef}_REVERSAL` | `TXN_{txnRef}_REVERSAL` | Clearing ↓, Source liability ↑ | Idempotent; references original |
| **8** | **Fee Collection** (not yet implemented) | 2000-{accNo} Cust Deposits | 4100 Fee Income | Fee amount | `FEE_{txnRef}` | `FEE_{txnRef}` | Liability ↓, Income ↑ | Reversal: refund posting |
| **9** | **Interest Accrual** (not yet implemented) | 2000-{accNo} Cust Deposits | 4000 Interest Income | Interest amount | `INT_{txnRef}` | `INT_{txnRef}` | Liability ↓, Income ↑ | Reversal: expense posting |

### Key Posting Principles

1. **Every monetary movement has a balanced journal entry** — debits = credits
2. **Saga intermediate states use clearing account (2900)** — not suspense or equity
3. **Reversals are new journal entries** — original entries remain immutable
4. **Posting identity includes stage suffix** — prevents duplicate posting on retries
5. **Control account (2000) is never posted directly** — only via sub-ledger aggregation

---

## 5. Saga Intermediate State Accounting

### Internal Transfer Flow (A → B)

```
Initial State:
  Customer A: 2000-A = 10,000 (liability)
  Customer B: 2000-B = 5,000 (liability)
  Clearing:   2900 = 0
  Control:    2000 = 15,000

Step 1 — Debit A (DebitConsumer):
  Journal Entry TXN_123_DEBIT:
    DR 2000-A  1,000
    CR 2900    1,000
  Result:
    2000-A = 9,000
    2900   = 1,000
    2000   = 15,000 (unchanged - control = sum of sub-ledgers)

Step 2 — Credit B (CreditConsumer):
  Journal Entry TXN_123_CREDIT:
    DR 2900    1,000
    CR 2000-B  1,000
  Result:
    2000-A = 9,000
    2000-B = 6,000
    2900   = 0
    2000   = 15,000

Step 3 — Credit Fails (Compensation via ReversalConsumer):
  Journal Entry TXN_123_REVERSAL:
    DR 2900    1,000
    CR 2000-A  1,000
  Result:
    2000-A = 10,000 (restored)
    2000-B = 5,000 (unchanged)
    2900   = 0
    2000   = 15,000
```

### Clearing Account Properties

| Property | Value |
|----------|-------|
| **Account** | 2900 — Internal Transfer Clearing |
| **Normal Balance** | CREDIT (liability-like) |
| **Balance Meaning** | Net outstanding transfer debits awaiting credit |
| **Expected Steady State** | Zero (all transfers complete) |
| **Non-Zero Indicates** | In-flight transfers, failed credits pending reversal |
| **Reconciliation** | Daily job checks for aged balances (>24h) |

---

## 6. Opening Balance Migration Strategy

### Current State (Pre-Ledger)

| Data Source | Current Representation |
|-------------|----------------------|
| Account balances | `accounts.balance` column |
| Transaction history | `account_statements` table |
| No GL | Single-entry only |

### Migration Approach

**Cutover Date:** Implementation deployment date (T0)

**Strategy:**
1. **No historical journal reconstruction** — do not fabricate past movements
2. **Opening balance journal at T0** — one balanced entry per existing account
3. **Control account initialization** — sum of all opening balances

### Opening Balance Journal (One per Account)

For each existing account with balance > 0:

| Journal Entry | Debit | Credit | Amount | Description |
|---------------|-------|--------|--------|-------------|
| `OB_{accNo}` | 3900 Opening Balance Equity | 2000-{accNo} Cust Deposits | Current balance | "Opening balance migration — account {accNo}" |

**Control Account Initialization:**
- After all individual OBs: `2000` control = `SUM(2000-{*})`
- `3900` Opening Balance Equity = `SUM(2000-{*})` (balanced)

### Verification

| Check | Method |
|-------|--------|
| Sub-ledger sum = Control | `SELECT SUM(balance) FROM accounts WHERE balance > 0` vs `SELECT SUM(credit-debit) FROM journal_lines WHERE account_code='2000'` |
| All accounts have sub-ledger | `SELECT account_number FROM accounts WHERE account_number NOT IN (SELECT REPLACE(account_code,'2000-','') FROM ledger_accounts WHERE account_code LIKE '2000-%')` |
| Trial balance balances | `GET /admin/ledger/trial-balance` after migration |

---

## 7. Account Status Mapping

| Ledger Account | Active When | Inactive When |
|----------------|-------------|---------------|
| 1000, 1100, 1900 | Always | Never |
| 2000 (control) | Always | Never |
| 2000-{accNo} | Account status = ACTIVE | Account status ≠ ACTIVE (CLOSED, FROZEN, DORMANT) |
| 2900 | Always | Never |
| 3000, 3900 | Always | Never |
| 4000, 4100, 4200, 5000, 5100, 5200 | Feature implemented | Feature not implemented |

---

## 8. Currency Handling

| Aspect | Rule |
|--------|------|
| **Base Currency** | INR (Indian Rupee) |
| **Multi-Currency** | Not supported in Sprint 2 (planned Phase 5) |
| **Journal Currency** | All journals in INR |
| **Conversion** | N/A — no FX in current scope |
| **Reporting** | Single currency totals |

---

## 9. Validation Rules

| Rule | Enforcement |
|------|-------------|
| Journal must have ≥2 lines | Application + DB |
| Total debits = total credits | Application + DB trigger |
| Each line: exactly one side > 0 | DB CHECK constraint |
| No negative amounts | DB CHECK constraint |
| Account must be active & posting eligible | Application |
| Currency consistent across entry | Application |
| Posting identity unique | DB UNIQUE constraint |
| Posted journals immutable | Application logic + DB permissions |
| Sub-ledger sum = control account | Daily reconciliation job |

---

## 10. Implementation Checklist

| Task | Status |
|------|--------|
| [ ] COA documented and reviewed | ✅ This document |
| [ ] Ledger accounts seeded via Flyway | 📋 P1-12 |
| [ ] Journal posting rules implemented | 📋 P1-13 |
| [ ] AccountService integration | 📋 P1-14 |
| [ ] Trial balance generation | 📋 P1-15 |
| [ ] Daily reconciliation job | 📋 P1-16 |
| [ ] DB trigger for balance enforcement | 📋 P1-17 |
| [ ] Reconciliation views | 📋 P1-18 |

---

## 11. Approvals

| Role | Name | Date | Status |
|------|------|------|--------|
| Principal Architect | — | — | ⏳ Pending |
| Senior Java Architect | — | — | ⏳ Pending |
| Core Banking Domain Expert | — | — | ⏳ Pending |
| Financial Accounting Lead | — | — | ⏳ Pending |

---

*End of Chart of Accounts Document*