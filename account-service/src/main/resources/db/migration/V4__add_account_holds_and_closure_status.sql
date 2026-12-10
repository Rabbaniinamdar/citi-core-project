-- V4: Add Account Holds table and CLOSURE_PENDING status
-- Implements P2-12 (Dual Balance with Holds) and P2-11 (Account Closure)

-- ─── account_holds table ────────────────────────────────────────────────────────
CREATE TABLE IF NOT EXISTS account_holds (
    id                      BIGINT          NOT NULL AUTO_INCREMENT,
    account_number          VARCHAR(20)     NOT NULL,
    business_transaction_ref VARCHAR(100)   NOT NULL,
    idempotency_ref         VARCHAR(150)    NOT NULL,
    amount                  DECIMAL(15,2)   NOT NULL,
    remaining_amount        DECIMAL(15,2)   NOT NULL,
    currency                CHAR(3)         NOT NULL DEFAULT 'INR',
    status                  ENUM('ACTIVE','CAPTURED','RELEASED','EXPIRED','PARTIALLY_CAPTURED') NOT NULL DEFAULT 'ACTIVE',
    purpose                 VARCHAR(200),
    created_at              DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at              DATETIME        ON UPDATE CURRENT_TIMESTAMP,
    expiry_timestamp        DATETIME,
    captured_at             DATETIME,
    released_at             DATETIME,
    version                 BIGINT          DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_hold_idempotency (idempotency_ref),
    INDEX idx_hold_account (account_number),
    INDEX idx_hold_status (status),
    INDEX idx_hold_expiry (expiry_timestamp),
    INDEX idx_hold_business_ref (business_transaction_ref)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ─── Update accounts table: add available_balance ──────────────────────────────
-- Note: available_balance column is already added in Account entity
-- This migration assumes the column was added via hibernate ddl-auto: validate
-- If running fresh, the column will be created by hibernate

-- ─── Update account_status enum to include CLOSURE_PENDING ─────────────────────
-- Note: The enum is stored as VARCHAR, so we just need to ensure the column can hold the new value
-- MySQL ENUM modification:
ALTER TABLE accounts MODIFY COLUMN status ENUM('ACTIVE','CLOSED','FROZEN','CLOSURE_PENDING') NOT NULL DEFAULT 'ACTIVE';

-- ─── Index for account holds queries ───────────────────────────────────────────
CREATE INDEX IF NOT EXISTS idx_hold_account ON account_holds (account_number);
CREATE INDEX IF NOT EXISTS idx_hold_status ON account_holds (status);
CREATE INDEX IF NOT EXISTS idx_hold_expiry ON account_holds (expiry_timestamp);
CREATE INDEX IF NOT EXISTS idx_hold_business_ref ON account_holds (business_transaction_ref);
CREATE INDEX IF NOT EXISTS idx_hold_idempotency ON account_holds (idempotency_ref);