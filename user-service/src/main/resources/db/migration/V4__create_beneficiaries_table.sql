-- V4: Create Beneficiaries Table
-- Implements P2-04: Beneficiary Management

CREATE TABLE IF NOT EXISTS beneficiaries (
    id                      BIGINT          NOT NULL AUTO_INCREMENT,
    auth_user_id            BIGINT          NOT NULL,
    nickname                VARCHAR(100)    NOT NULL,
    account_number          VARCHAR(30)     NOT NULL,
    ifsc_code               VARCHAR(11)     NOT NULL,
    beneficiary_name        VARCHAR(100),
    verification_status     ENUM('PENDING_VERIFICATION','VERIFICATION_IN_PROGRESS','VERIFIED','VERIFICATION_FAILED') NOT NULL DEFAULT 'PENDING_VERIFICATION',
    verification_provider_ref VARCHAR(100),
    verification_timestamp  DATETIME,
    verification_failure_reason TEXT,
    active                  BOOLEAN         NOT NULL DEFAULT TRUE,
    created_at              DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at              DATETIME        ON UPDATE CURRENT_TIMESTAMP,
    version                 BIGINT          DEFAULT 0,

    PRIMARY KEY (id),
    UNIQUE KEY uk_beneficiary_owner_account (auth_user_id, account_number, ifsc_code),
    INDEX idx_beneficiary_auth_user (auth_user_id),
    INDEX idx_beneficiary_account (account_number),
    INDEX idx_beneficiary_status (verification_status),
    INDEX idx_beneficiary_active (active)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;