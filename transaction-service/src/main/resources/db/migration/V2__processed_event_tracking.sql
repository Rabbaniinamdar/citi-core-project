-- V2: Processed Event Tracking for Consumer Idempotency
-- Implements P3-08: Database-Backed Consumer Idempotency
--
-- This table tracks which Kafka events have been processed to prevent
-- duplicate financial effects from at-least-once delivery semantics.
--
-- The combination of (event_type, event_id) uniquely identifies a processed event.
-- This prevents:
--   - Duplicate journal entries
--   - Duplicate account statements
--   - Duplicate transaction status updates
--   - Any other financial side effects

CREATE TABLE IF NOT EXISTS processed_events (
    id                      BIGINT          NOT NULL AUTO_INCREMENT,
    event_type              VARCHAR(100)    NOT NULL,           -- e.g., 'debit-success', 'credit-success', 'reversal-success'
    event_id                VARCHAR(255)    NOT NULL,           -- Unique event identifier from source
    service_name            VARCHAR(100)    NOT NULL,           -- e.g., 'transaction-service', 'account-service'
    processed_at            DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    processing_result       VARCHAR(50),                      -- 'SUCCESS', 'FAILED', 'PARTIAL'
    error_message           TEXT,
    PRIMARY KEY (id),
    UNIQUE KEY uk_processed_event (event_type, event_id, service_name),
    INDEX idx_processed_event_type (event_type, processed_at),
    INDEX idx_processed_event_service (service_name, processed_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Comment: This table is the authoritative source for duplicate prevention.
-- Use it to check if an event has already been processed before applying financial effects.