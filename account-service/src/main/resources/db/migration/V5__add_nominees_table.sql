-- V5: Add Nominees Table
-- Implements P2-15 (Nominee Management)
-- Allows adding/deleting nominees for account closure purposes

CREATE TABLE IF NOT EXISTS nominees (
    id                              BIGINT          NOT NULL AUTO_INCREMENT,
    account_number                  VARCHAR(20)     NOT NULL,
    auth_user_id                    BIGINT          NOT NULL,
    nominee_name                    VARCHAR(100)    NOT NULL,
    nominee_relationship            VARCHAR(50),
    nominee_dob                     DATE,
    nominee_address                 VARCHAR(500),
    nominee_contact                 VARCHAR(20),
    nominee_email                   VARCHAR(100),
    nominee_id_type                 VARCHAR(50),
    nominee_id_number               VARCHAR(50),
    is_active                       TINYINT(1)      NOT NULL DEFAULT 1,
    percentage_share                DECIMAL(5,2)    DEFAULT 100.00,
    created_at                      DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at                      DATETIME        ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_nominee_account_active (account_number, is_active),
    INDEX idx_nominee_account (account_number),
    INDEX idx_nominee_user (auth_user_id),
    INDEX idx_nominee_active (is_active)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Comment on table
COMMENT ON TABLE nominees = 'Account nominees for inheritance/closure purposes';
COMMENT ON COLUMN nominees.is_active IS 'True if nominee is currently active';