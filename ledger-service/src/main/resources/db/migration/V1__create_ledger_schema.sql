-- V1: Create Ledger Schema for Double-Entry General Ledger
-- Implements P1-12: ledger_accounts, journal_entries, journal_lines tables
-- Reference: DEC-007, ADR-007

-- ─── ledger_accounts ────────────────────────────────────────────────────────────
-- Chart of Accounts - General Ledger accounts
CREATE TABLE IF NOT EXISTS ledger_accounts (
    id                      BIGINT          NOT NULL AUTO_INCREMENT,
    code                    VARCHAR(50)     NOT NULL,           -- e.g., '1000', '2000-CITI123456789012'
    name                    VARCHAR(200)    NOT NULL,
    category                ENUM('ASSET','LIABILITY','EQUITY','INCOME','EXPENSE') NOT NULL,
    normal_balance_side     ENUM('DEBIT','CREDIT') NOT NULL,
    currency                CHAR(3)         NOT NULL DEFAULT 'INR',
    parent_code             VARCHAR(50),                      -- For hierarchy (e.g., '2000' for '2000-CITI...')
    is_control_account      BOOLEAN         NOT NULL DEFAULT FALSE,
    is_posting_eligible     BOOLEAN         NOT NULL DEFAULT TRUE,
    is_active               BOOLEAN         NOT NULL DEFAULT TRUE,
    description             VARCHAR(500),
    created_at              DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at              DATETIME        ON UPDATE CURRENT_TIMESTAMP,
    created_by              VARCHAR(100),
    PRIMARY KEY (id),
    UNIQUE KEY uk_ledger_account_code (code),
    INDEX idx_ledger_account_category (category),
    INDEX idx_ledger_account_parent (parent_code),
    INDEX idx_ledger_account_active (is_active)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ─── journal_entries ────────────────────────────────────────────────────────────
-- Journal entry header - one per business transaction/event
CREATE TABLE IF NOT EXISTS journal_entries (
    id                      BIGINT          NOT NULL AUTO_INCREMENT,
    journal_ref             VARCHAR(100)    NOT NULL,           -- Unique journal reference (e.g., 'JE-TXN-123')
    txn_ref                 VARCHAR(100)    NOT NULL,           -- Business transaction reference
    posting_identity        VARCHAR(150)    NOT NULL,           -- Idempotency key (e.g., 'TXN-123_DEBIT')
    event_type              VARCHAR(50)     NOT NULL,           -- e.g., 'DEPOSIT', 'WITHDRAWAL', 'TRANSFER_DEBIT', 'TRANSFER_CREDIT', 'REVERSAL'
    status                  ENUM('DRAFT','POSTED','REVERSED') NOT NULL DEFAULT 'DRAFT',
    accounting_date         DATE            NOT NULL,           -- Accounting date (may differ from created)
    currency                CHAR(3)         NOT NULL DEFAULT 'INR',
    description             TEXT,
    original_journal_ref    VARCHAR(100),                     -- For reversals: references original journal
    correlation_id          VARCHAR(100),                     -- For tracing across services
    source_service          VARCHAR(50)     NOT NULL,         -- e.g., 'account-service', 'transaction-service'
    created_at              DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    posted_at               DATETIME,                         -- When status changed to POSTED
    posted_by               VARCHAR(100),
    PRIMARY KEY (id),
    UNIQUE KEY uk_journal_entry_journal_ref (journal_ref),
    UNIQUE KEY uk_journal_entry_posting_identity (posting_identity),
    INDEX idx_journal_entry_txn_ref (txn_ref),
    INDEX idx_journal_entry_status (status),
    INDEX idx_journal_entry_accounting_date (accounting_date),
    INDEX idx_journal_entry_correlation_id (correlation_id),
    INDEX idx_journal_entry_source_service (source_service)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ─── journal_lines ──────────────────────────────────────────────────────────────
-- Individual debit/credit lines within a journal entry
CREATE TABLE IF NOT EXISTS journal_lines (
    id                      BIGINT          NOT NULL AUTO_INCREMENT,
    journal_entry_id        BIGINT          NOT NULL,
    account_code            VARCHAR(50)     NOT NULL,           -- References ledger_accounts.code
    direction               ENUM('DEBIT','CREDIT') NOT NULL,
    amount                  DECIMAL(19,4)   NOT NULL,           -- Always positive
    line_sequence           INT             NOT NULL,           -- Order within journal entry
    customer_account_number VARCHAR(20),                      -- Link to customer account if applicable
    description             VARCHAR(500),
    created_at              DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    FOREIGN KEY (journal_entry_id) REFERENCES journal_entries(id) ON DELETE RESTRICT,
    INDEX idx_journal_line_account_code (account_code),
    INDEX idx_journal_line_customer_account (customer_account_number),
    UNIQUE KEY uk_journal_line_entry_seq (journal_entry_id, line_sequence)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- ─── Database Constraints for Financial Integrity ───────────────────────────────

-- Journal line: exactly one side has positive amount
ALTER TABLE journal_lines
    ADD CONSTRAINT chk_journal_line_one_side
    CHECK ((direction = 'DEBIT' AND amount > 0) OR (direction = 'CREDIT' AND amount > 0));

-- Journal line: amount must be positive
ALTER TABLE journal_lines
    ADD CONSTRAINT chk_journal_line_positive_amount
    CHECK (amount > 0);

-- ─── Seed Chart of Accounts ─────────────────────────────────────────────────────
-- Insert core COA accounts (idempotent via INSERT IGNORE)

-- ASSET accounts
INSERT IGNORE INTO ledger_accounts (code, name, category, normal_balance_side, currency, is_control_account, is_posting_eligible, is_active, description, created_by) VALUES
('1000', 'Cash & Cash Equivalents', 'ASSET', 'DEBIT', 'INR', FALSE, TRUE, TRUE, 'Physical cash, ATM cash, vault cash', 'SYSTEM'),
('1100', 'Central Bank Deposits', 'ASSET', 'DEBIT', 'INR', FALSE, TRUE, TRUE, 'RBI reserve accounts, settlement balances', 'SYSTEM'),
('1200', 'Loans & Advances', 'ASSET', 'DEBIT', 'INR', FALSE, TRUE, FALSE, 'Loan assets (future use)', 'SYSTEM'),
('1300', 'Investments', 'ASSET', 'DEBIT', 'INR', FALSE, TRUE, FALSE, 'Treasury investments (future use)', 'SYSTEM'),
('1900', 'Suspense Asset', 'ASSET', 'DEBIT', 'INR', FALSE, TRUE, TRUE, 'Temporary holding for unresolved debits', 'SYSTEM');

-- LIABILITY accounts
INSERT IGNORE INTO ledger_accounts (code, name, category, normal_balance_side, currency, parent_code, is_control_account, is_posting_eligible, is_active, description, created_by) VALUES
('2000', 'Customer Deposits (Control)', 'LIABILITY', 'CREDIT', 'INR', NULL, TRUE, FALSE, TRUE, 'Control account — sum of all customer sub-ledgers', 'SYSTEM'),
('2100', 'Interbank Borrowings', 'LIABILITY', 'CREDIT', 'INR', NULL, FALSE, TRUE, FALSE, 'Borrowings from other banks (future)', 'SYSTEM'),
('2200', 'Other Liabilities', 'LIABILITY', 'CREDIT', 'INR', NULL, FALSE, TRUE, FALSE, 'Accrued expenses, provisions (future)', 'SYSTEM'),
('2900', 'Internal Transfer Clearing', 'LIABILITY', 'CREDIT', 'INR', NULL, FALSE, TRUE, TRUE, 'Clearing account for async saga transfers', 'SYSTEM');

-- EQUITY accounts
INSERT IGNORE INTO ledger_accounts (code, name, category, normal_balance_side, currency, is_control_account, is_posting_eligible, is_active, description, created_by) VALUES
('3000', 'Share Capital', 'EQUITY', 'CREDIT', 'INR', FALSE, TRUE, TRUE, 'Issued share capital', 'SYSTEM'),
('3100', 'Reserves', 'EQUITY', 'CREDIT', 'INR', FALSE, TRUE, FALSE, 'Statutory reserves (future)', 'SYSTEM'),
('3200', 'Retained Earnings', 'EQUITY', 'CREDIT', 'INR', FALSE, TRUE, FALSE, 'Accumulated profits (future)', 'SYSTEM'),
('3900', 'Opening Balance Equity', 'EQUITY', 'CREDIT', 'INR', FALSE, TRUE, TRUE, 'One-time account for initial balance migration', 'SYSTEM');

-- INCOME accounts
INSERT IGNORE INTO ledger_accounts (code, name, category, normal_balance_side, currency, is_control_account, is_posting_eligible, is_active, description, created_by) VALUES
('4000', 'Interest Income', 'INCOME', 'CREDIT', 'INR', FALSE, TRUE, FALSE, 'Interest earned on loans (future)', 'SYSTEM'),
('4100', 'Fee Income', 'INCOME', 'CREDIT', 'INR', FALSE, TRUE, FALSE, 'Account fees, transaction fees (future)', 'SYSTEM'),
('4200', 'Other Income', 'INCOME', 'CREDIT', 'INR', FALSE, TRUE, FALSE, 'Miscellaneous income (future)', 'SYSTEM');

-- EXPENSE accounts
INSERT IGNORE INTO ledger_accounts (code, name, category, normal_balance_side, currency, is_control_account, is_posting_eligible, is_active, description, created_by) VALUES
('5000', 'Interest Expense', 'EXPENSE', 'DEBIT', 'INR', FALSE, TRUE, FALSE, 'Interest paid on deposits (future)', 'SYSTEM'),
('5100', 'Operating Expenses', 'EXPENSE', 'DEBIT', 'INR', FALSE, TRUE, FALSE, 'General operating costs (future)', 'SYSTEM'),
('5200', 'Provisions', 'EXPENSE', 'DEBIT', 'INR', FALSE, TRUE, FALSE, 'Loan loss provisions (future)', 'SYSTEM');