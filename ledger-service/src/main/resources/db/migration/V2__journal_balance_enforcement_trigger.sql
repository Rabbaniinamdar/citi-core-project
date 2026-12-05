-- V2: Journal Balance Enforcement Trigger
-- Implements P1-17: Database-level enforcement that only balanced journals can be POSTED
-- Reference: DEC-007, ADR-007
--
-- IMPORTANT: MySQL triggers execute per row. Since journal entries have multiple lines
-- inserted sequentially, we cannot validate balance on each line insert.
--
-- SOLUTION: Use a controlled posting lifecycle:
-- 1. Journal entry created in DRAFT status
-- 2. All journal lines inserted (application validates balance before posting)
-- 3. Application updates status to POSTED
-- 4. Trigger on status transition to POSTED validates complete journal balance

DELIMITER $$

-- Trigger to enforce journal balance when status changes to POSTED
CREATE TRIGGER trg_journal_entry_posting_balance
BEFORE UPDATE ON journal_entries
FOR EACH ROW
BEGIN
    DECLARE v_debit_sum DECIMAL(19,4);
    DECLARE v_credit_sum DECIMAL(19,4);
    DECLARE v_line_count INT;

    -- Only validate when status is being changed TO POSTED
    IF NEW.status = 'POSTED' AND (OLD.status <> 'POSTED' OR OLD.status IS NULL) THEN

        -- Count lines for this journal entry
        SELECT COUNT(*) INTO v_line_count
        FROM journal_lines
        WHERE journal_entry_id = NEW.id;

        -- Must have at least 2 lines (double-entry)
        IF v_line_count < 2 THEN
            SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Journal entry must have at least 2 lines for double-entry';
        END IF;

        -- Calculate total debits and credits
        SELECT
            COALESCE(SUM(CASE WHEN direction = 'DEBIT' THEN amount ELSE 0 END), 0),
            COALESCE(SUM(CASE WHEN direction = 'CREDIT' THEN amount ELSE 0 END), 0)
        INTO v_debit_sum, v_credit_sum
        FROM journal_lines
        WHERE journal_entry_id = NEW.id;

        -- Enforce balance: total debits must equal total credits
        IF v_debit_sum <> v_credit_sum THEN
            SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = CONCAT('Journal entry must balance: debits=', v_debit_sum, ', credits=', v_credit_sum);
        END IF;

        -- Set posted_at timestamp
        SET NEW.posted_at = CURRENT_TIMESTAMP;
        SET NEW.posted_by = COALESCE(NEW.posted_by, 'SYSTEM');

    END IF;

    -- Prevent modification of POSTED journal entries
    IF OLD.status = 'POSTED' AND NEW.status <> 'POSTED' THEN
        SIGNAL SQLSTATE '45000'
        SET MESSAGE_TEXT = 'Cannot change status of a POSTED journal entry. Use reversal instead.';
    END IF;

    -- Prevent modification of POSTED journal entry fields
    IF OLD.status = 'POSTED' THEN
        IF NEW.journal_ref <> OLD.journal_ref
           OR NEW.txn_ref <> OLD.txn_ref
           OR NEW.posting_identity <> OLD.posting_identity
           OR NEW.event_type <> OLD.event_type
           OR NEW.accounting_date <> OLD.accounting_date
           OR NEW.currency <> OLD.currency
           OR NEW.description <> OLD.description
           OR NEW.original_journal_ref <> OLD.original_journal_ref
           OR NEW.correlation_id <> OLD.correlation_id
           OR NEW.source_service <> OLD.source_service THEN
            SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Cannot modify fields of a POSTED journal entry';
        END IF;
    END IF;

END$$

-- Trigger to prevent deletion of POSTED journal entries
CREATE TRIGGER trg_journal_entry_prevent_delete_posted
BEFORE DELETE ON journal_entries
FOR EACH ROW
BEGIN
    IF OLD.status = 'POSTED' THEN
        SIGNAL SQLSTATE '45000'
        SET MESSAGE_TEXT = 'Cannot delete a POSTED journal entry. Use reversal instead.';
    END IF;
END$$

-- Trigger to prevent modification of journal lines for POSTED entries
CREATE TRIGGER trg_journal_line_prevent_modify_posted
BEFORE UPDATE ON journal_lines
FOR EACH ROW
BEGIN
    DECLARE v_status ENUM('DRAFT','POSTED','REVERSED');

    SELECT status INTO v_status
    FROM journal_entries
    WHERE id = NEW.journal_entry_id;

    IF v_status = 'POSTED' THEN
        SIGNAL SQLSTATE '45000'
        SET MESSAGE_TEXT = 'Cannot modify journal lines of a POSTED journal entry';
    END IF;
END$$

-- Trigger to prevent deletion of journal lines for POSTED entries
CREATE TRIGGER trg_journal_line_prevent_delete_posted
BEFORE DELETE ON journal_lines
FOR EACH ROW
BEGIN
    DECLARE v_status ENUM('DRAFT','POSTED','REVERSED');

    SELECT status INTO v_status
    FROM journal_entries
    WHERE id = OLD.journal_entry_id;

    IF v_status = 'POSTED' THEN
        SIGNAL SQLSTATE '45000'
        SET MESSAGE_TEXT = 'Cannot delete journal lines of a POSTED journal entry';
    END IF;
END$$

-- Trigger to prevent insertion of journal lines for POSTED entries
CREATE TRIGGER trg_journal_line_prevent_insert_posted
BEFORE INSERT ON journal_lines
FOR EACH ROW
BEGIN
    DECLARE v_status ENUM('DRAFT','POSTED','REVERSED');

    SELECT status INTO v_status
    FROM journal_entries
    WHERE id = NEW.journal_entry_id;

    IF v_status = 'POSTED' THEN
        SIGNAL SQLSTATE '45000'
        SET MESSAGE_TEXT = 'Cannot add lines to a POSTED journal entry';
    END IF;
END$$

DELIMITER ;

-- ─── Index for Trigger Performance ──────────────────────────────────────────────
-- Composite index for efficient balance calculation
CREATE INDEX idx_journal_lines_entry_direction ON journal_lines (journal_entry_id, direction);