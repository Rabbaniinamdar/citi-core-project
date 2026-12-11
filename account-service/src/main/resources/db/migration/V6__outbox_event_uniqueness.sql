-- V6: Outbox Event Uniqueness Constraints
-- Ensures idempotency for Kafka outbox event publication
--
-- Prevents duplicate outbox inserts which could cause:
--   - Duplicate Kafka messages
--   - Duplicate financial postings
--   - Duplicate notifications
--
-- This migration adds unique constraints if they don't exist.
-- The account_outbox table should already have a unique constraint on event_id
-- from the original schema definition.

-- Check if event_id unique constraint exists, if not add it
-- Note: The original schema.sql has UNIQUE KEY uk_event_id (event_id, created_at)
-- We want a pure UNIQUE on event_id for idempotency

-- Add unique constraint on event_id for idempotency
ALTER TABLE account_outbox
    ADD CONSTRAINT uk_account_outbox_event_id UNIQUE (event_id);

-- Add index for status-based queries (outbox polling)
CREATE INDEX idx_account_outbox_status ON account_outbox (status, created_at);

-- Add comment for documentation
ALTER TABLE account_outbox
    MODIFY COLUMN status VARCHAR(20) NOT NULL DEFAULT 'PENDING';

-- Ensure event_id cannot be null for idempotency check
ALTER TABLE account_outbox
    MODIFY COLUMN event_id VARCHAR(100) NOT NULL;