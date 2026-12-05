-- V3: Reconciliation Monitoring Views
-- Implements P1-18: Database views for financial monitoring and reconciliation
-- Reference: DEC-007, ADR-007

-- ─── View: Account Balance vs Statement vs Ledger ───────────────────────────────
-- Compares account-service balance, statement-derived balance, and ledger-derived balance
CREATE OR REPLACE VIEW v_account_balance_reconciliation AS
SELECT
    a.account_number,
    a.auth_user_id,
    a.account_type,
    a.balance AS account_balance,
    a.status AS account_status,
    a.currency,

    -- Statement-derived balance (latest statement per account)
    COALESCE(s.latest_balance, 0) AS statement_balance,

    -- Ledger-derived balance for this customer's deposit liability
    COALESCE(l.ledger_balance, 0) AS ledger_balance,

    -- Differences
    (a.balance - COALESCE(s.latest_balance, 0)) AS account_vs_statement_diff,
    (a.balance - COALESCE(l.ledger_balance, 0)) AS account_vs_ledger_diff,
    (COALESCE(s.latest_balance, 0) - COALESCE(l.ledger_balance, 0)) AS statement_vs_ledger_diff,

    -- Reconciliation status
    CASE
        WHEN a.balance = COALESCE(s.latest_balance, 0)
         AND a.balance = COALESCE(l.ledger_balance, 0) THEN 'MATCHED'
        WHEN a.balance <> COALESCE(s.latest_balance, 0)
         AND a.balance = COALESCE(l.ledger_balance, 0) THEN 'STATEMENT_MISMATCH'
        WHEN a.balance = COALESCE(s.latest_balance, 0)
         AND a.balance <> COALESCE(l.ledger_balance, 0) THEN 'LEDGER_MISMATCH'
        ELSE 'MULTI_MISMATCH'
    END AS reconciliation_status,

    -- Last statement date
    s.latest_statement_date,

    -- Last ledger posting date for this account
    l.latest_ledger_date

FROM citicore_account.accounts a

-- Latest statement balance per account
LEFT JOIN (
    SELECT
        account_number,
        balance_after_txn AS latest_balance,
        created_at AS latest_statement_date
    FROM citicore_account.account_statements s1
    WHERE created_at = (
        SELECT MAX(created_at)
        FROM citicore_account.account_statements s2
        WHERE s2.account_number = s1.account_number
    )
) s ON a.account_number = s.account_number

-- Ledger balance for customer deposit sub-ledger (2000-{account_number})
LEFT JOIN (
    SELECT
        REPLACE(jl.account_code, '2000-', '') AS account_number,
        SUM(CASE WHEN jl.direction = 'DEBIT' THEN jl.amount ELSE -jl.amount END) AS ledger_balance,
        MAX(je.accounting_date) AS latest_ledger_date
    FROM journal_lines jl
    INNER JOIN journal_entries je ON jl.journal_entry_id = je.id
    WHERE je.status = 'POSTED'
      AND jl.account_code LIKE '2000-%'
      AND je.currency = 'INR'
    GROUP BY REPLACE(jl.account_code, '2000-', '')
) l ON a.account_number = l.account_number

WHERE a.status IN ('ACTIVE', 'DORMANT', 'FROZEN');

-- ─── View: General Ledger Account Balances ──────────────────────────────────────
-- Current balance for each GL account (posted entries only)
CREATE OR REPLACE VIEW v_ledger_account_balances AS
SELECT
    la.code AS account_code,
    la.name AS account_name,
    la.category,
    la.normal_balance_side,
    la.currency,
    la.is_control_account,
    la.is_active,

    COALESCE(SUM(CASE WHEN jl.direction = 'DEBIT' THEN jl.amount ELSE 0 END), 0) AS total_debits,
    COALESCE(SUM(CASE WHEN jl.direction = 'CREDIT' THEN jl.amount ELSE 0 END), 0) AS total_credits,

    -- Calculated balance based on normal balance side
    CASE la.normal_balance_side
        WHEN 'DEBIT' THEN COALESCE(SUM(CASE WHEN jl.direction = 'DEBIT' THEN jl.amount ELSE -jl.amount END), 0)
        WHEN 'CREDIT' THEN COALESCE(SUM(CASE WHEN jl.direction = 'CREDIT' THEN jl.amount ELSE -jl.amount END), 0)
    END AS calculated_balance,

    -- For control accounts, show sub-ledger count
    CASE
        WHEN la.is_control_account THEN (
            SELECT COUNT(*)
            FROM ledger_accounts sub
            WHERE sub.parent_code = la.code
              AND sub.is_active = TRUE
        )
        ELSE NULL
    END AS sub_ledger_count,

    MAX(je.accounting_date) AS latest_posting_date

FROM ledger_accounts la
LEFT JOIN journal_lines jl ON la.code = jl.account_code
LEFT JOIN journal_entries je ON jl.journal_entry_id = je.id AND je.status = 'POSTED'
WHERE la.is_active = TRUE
GROUP BY la.code, la.name, la.category, la.normal_balance_side, la.currency, la.is_control_account, la.is_active;

-- ─── View: Journal Entry Balance Verification ───────────────────────────────────
-- Verify all POSTED journals are balanced
CREATE OR REPLACE VIEW v_journal_balance_verification AS
SELECT
    je.id AS journal_entry_id,
    je.journal_ref,
    je.txn_ref,
    je.posting_identity,
    je.event_type,
    je.status,
    je.accounting_date,
    je.currency,
    je.source_service,
    je.posted_at,

    COUNT(jl.id) AS line_count,
    COALESCE(SUM(CASE WHEN jl.direction = 'DEBIT' THEN jl.amount ELSE 0 END), 0) AS total_debits,
    COALESCE(SUM(CASE WHEN jl.direction = 'CREDIT' THEN jl.amount ELSE 0 END), 0) AS total_credits,

    CASE
        WHEN COALESCE(SUM(CASE WHEN jl.direction = 'DEBIT' THEN jl.amount ELSE 0 END), 0)
             = COALESCE(SUM(CASE WHEN jl.direction = 'CREDIT' THEN jl.amount ELSE 0 END), 0)
        THEN 'BALANCED'
        ELSE 'UNBALANCED'
    END AS balance_status

FROM journal_entries je
LEFT JOIN journal_lines jl ON je.id = jl.journal_entry_id
WHERE je.status = 'POSTED'
GROUP BY je.id, je.journal_ref, je.txn_ref, je.posting_identity, je.event_type,
         je.status, je.accounting_date, je.currency, je.source_service, je.posted_at;

-- ─── View: Unbalanced/Invalid Journal Detection ─────────────────────────────────
-- Find journals that failed balance validation (should be empty if trigger works)
CREATE OR REPLACE VIEW v_unbalanced_journals AS
SELECT *
FROM v_journal_balance_verification
WHERE balance_status = 'UNBALANCED'
   OR line_count < 2;

-- ─── View: Transfer Clearing Account Analysis ───────────────────────────────────
-- Monitor internal transfer clearing account (2900) for aged/outstanding items
CREATE OR REPLACE VIEW v_clearing_account_analysis AS
SELECT
    je.txn_ref,
    je.posting_identity,
    je.accounting_date,
    je.status,
    je.description,
    je.source_service,

    -- Debit stage (from account → clearing)
    MAX(CASE WHEN jl.account_code LIKE '2000-%' AND jl.direction = 'DEBIT' THEN jl.amount END) AS debit_amount,
    MAX(CASE WHEN jl.account_code LIKE '2000-%' AND jl.direction = 'DEBIT' THEN jl.customer_account_number END) AS from_account,

    -- Credit stage (clearing → to account)
    MAX(CASE WHEN jl.account_code LIKE '2000-%' AND jl.direction = 'CREDIT' THEN jl.amount END) AS credit_amount,
    MAX(CASE WHEN jl.account_code LIKE '2000-%' AND jl.direction = 'CREDIT' THEN jl.customer_account_number END) AS to_account,

    -- Clearing line
    MAX(CASE WHEN jl.account_code = '2900' AND jl.direction = 'CREDIT' THEN jl.amount END) AS clearing_credit,
    MAX(CASE WHEN jl.account_code = '2900' AND jl.direction = 'DEBIT' THEN jl.amount END) AS clearing_debit,

    -- Age in days
    DATEDIFF(CURDATE(), je.accounting_date) AS age_days,

    -- Stage classification
    CASE
        WHEN MAX(CASE WHEN jl.account_code = '2900' AND jl.direction = 'CREDIT' THEN jl.amount END) > 0
         AND MAX(CASE WHEN jl.account_code = '2900' AND jl.direction = 'DEBIT' THEN jl.amount END) = 0
        THEN 'DEBIT_STAGE_ONLY'
        WHEN MAX(CASE WHEN jl.account_code = '2900' AND jl.direction = 'DEBIT' THEN jl.amount END) > 0
         AND MAX(CASE WHEN jl.account_code = '2900' AND jl.direction = 'CREDIT' THEN jl.amount END) > 0
        THEN 'COMPLETED'
        WHEN MAX(CASE WHEN jl.account_code = '2900' AND jl.direction = 'DEBIT' THEN jl.amount END) > 0
         AND MAX(CASE WHEN jl.account_code = '2900' AND jl.direction = 'CREDIT' THEN jl.amount END) = 0
        THEN 'REVERSAL_STAGE'
        ELSE 'UNKNOWN'
    END AS transfer_stage

FROM journal_entries je
LEFT JOIN journal_lines jl ON je.id = jl.journal_entry_id
WHERE je.status = 'POSTED'
  AND (jl.account_code = '2900' OR jl.account_code LIKE '2000-%')
  AND je.event_type IN ('TRANSFER_DEBIT', 'TRANSFER_CREDIT', 'REVERSAL')
GROUP BY je.id, je.txn_ref, je.posting_identity, je.accounting_date, je.status,
         je.description, je.source_service
HAVING MAX(CASE WHEN jl.account_code = '2900' THEN jl.amount END) IS NOT NULL;

-- ─── View: Reconciliation Discrepancies Summary ──────────────────────────────────
-- Summary of all reconciliation discrepancies for monitoring dashboard
CREATE OR REPLACE VIEW v_reconciliation_discrepancies AS
SELECT
    'ACCOUNT_VS_STATEMENT' AS discrepancy_type,
    account_number AS reference_id,
    account_vs_statement_diff AS difference_amount,
    'Account balance differs from latest statement' AS description,
    account_status,
    latest_statement_date AS reference_date
FROM v_account_balance_reconciliation
WHERE account_vs_statement_diff <> 0

UNION ALL

SELECT
    'ACCOUNT_VS_LEDGER' AS discrepancy_type,
    account_number AS reference_id,
    account_vs_ledger_diff AS difference_amount,
    'Account balance differs from ledger-derived balance' AS description,
    account_status,
    latest_ledger_date AS reference_date
FROM v_account_balance_reconciliation
WHERE account_vs_ledger_diff <> 0

UNION ALL

SELECT
    'STATEMENT_VS_LEDGER' AS discrepancy_type,
    account_number AS reference_id,
    statement_vs_ledger_diff AS difference_amount,
    'Statement balance differs from ledger-derived balance' AS description,
    account_status,
    GREATEST(latest_statement_date, latest_ledger_date) AS reference_date
FROM v_account_balance_reconciliation
WHERE statement_vs_ledger_diff <> 0

UNION ALL

SELECT
    'UNBALANCED_JOURNAL' AS discrepancy_type,
    journal_ref AS reference_id,
    (total_debits - total_credits) AS difference_amount,
    CONCAT('Journal debits (', total_debits, ') != credits (', total_credits, ')') AS description,
    status AS account_status,
    accounting_date AS reference_date
FROM v_journal_balance_verification
WHERE balance_status = 'UNBALANCED'

UNION ALL

SELECT
    'AGED_CLEARING' AS discrepancy_type,
    txn_ref AS reference_id,
    COALESCE(clearing_credit, 0) - COALESCE(clearing_debit, 0) AS difference_amount,
    CONCAT('Transfer ', transfer_stage, ' aged ', age_days, ' days') AS description,
    status AS account_status,
    accounting_date AS reference_date
FROM v_clearing_account_analysis
WHERE transfer_stage IN ('DEBIT_STAGE_ONLY', 'REVERSAL_STAGE')
  AND age_days > 1;  -- Aged > 1 day

-- ─── View: Trial Balance Summary ────────────────────────────────────────────────
-- Pre-aggregated trial balance for reporting
CREATE OR REPLACE VIEW v_trial_balance AS
SELECT
    la.category,
    la.code AS account_code,
    la.name AS account_name,
    la.normal_balance_side,
    la.currency,

    COALESCE(SUM(CASE WHEN jl.direction = 'DEBIT' THEN jl.amount ELSE 0 END), 0) AS total_debits,
    COALESCE(SUM(CASE WHEN jl.direction = 'CREDIT' THEN jl.amount ELSE 0 END), 0) AS total_credits,

    CASE la.normal_balance_side
        WHEN 'DEBIT' THEN COALESCE(SUM(CASE WHEN jl.direction = 'DEBIT' THEN jl.amount ELSE -jl.amount END), 0)
        WHEN 'CREDIT' THEN COALESCE(SUM(CASE WHEN jl.direction = 'CREDIT' THEN jl.amount ELSE -jl.amount END), 0)
    END AS closing_balance

FROM ledger_accounts la
LEFT JOIN journal_lines jl ON la.code = jl.account_code
LEFT JOIN journal_entries je ON jl.journal_entry_id = je.id AND je.status = 'POSTED'
WHERE la.is_active = TRUE
  AND la.is_posting_eligible = TRUE
GROUP BY la.category, la.code, la.name, la.normal_balance_side, la.currency
ORDER BY la.category, la.code;