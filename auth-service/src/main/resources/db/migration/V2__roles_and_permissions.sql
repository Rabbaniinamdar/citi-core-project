-- V2: Roles and Permissions
-- Creates roles, permissions, and role_permissions join table
-- Adds Permission entity table and role_permissions many-to-many relationship

-- =============================================================================
-- PERMISSIONS TABLE
-- =============================================================================
CREATE TABLE IF NOT EXISTS `permissions` (
    `id` BIGINT NOT NULL AUTO_INCREMENT,
    `name` VARCHAR(100) NOT NULL,
    `description` VARCHAR(500) NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_permissions_name` (`name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- Insert all permissions from RBAC documentation
INSERT IGNORE INTO `permissions` (`name`, `description`) VALUES
    ('CUSTOMER_PROFILE_READ', 'Read own customer profile'),
    ('CUSTOMER_PROFILE_WRITE', 'Update own customer profile'),
    ('CUSTOMER_PROFILE_READ_ALL', 'Read any customer profile (staff)'),
    ('KYC_DOCUMENT_UPLOAD', 'Upload KYC documents'),
    ('KYC_DOCUMENT_READ', 'Read KYC documents'),
    ('KYC_CASE_ASSIGN', 'Assign KYC case to officer'),
    ('KYC_CASE_REVIEW', 'Review KYC case (Maker)'),
    ('KYC_CASE_RECOMMEND', 'Recommend approve/reject'),
    ('KYC_CASE_REQUEST_INFO', 'Request additional info'),
    ('KYC_CASE_APPROVE', 'Approve KYC case (Checker)'),
    ('KYC_CASE_REJECT', 'Reject KYC case (Checker)'),
    ('KYC_CASE_RETURN', 'Return case for review'),
    ('KYC_CASE_ESCALATE', 'Escalate exceptional case'),
    ('KYC_AUDIT_READ', 'Read KYC audit trail'),
    ('ACCOUNT_CREATE', 'Create new account'),
    ('ACCOUNT_READ', 'Read account details'),
    ('ACCOUNT_DEPOSIT', 'Deposit funds'),
    ('ACCOUNT_WITHDRAW', 'Withdraw funds'),
    ('ACCOUNT_TRANSFER', 'Transfer funds'),
    ('ACCOUNT_STATEMENT', 'View account statements'),
    ('ACCOUNT_CLOSE', 'Close account'),
    ('TRANSFER_INITIATE', 'Initiate fund transfer'),
    ('TRANSFER_HISTORY', 'View transfer history'),
    ('TRANSFER_MONITOR', 'Monitor all transfers'),
    ('ADMIN_USER_MANAGE', 'Manage users'),
    ('ADMIN_ROLE_ASSIGN', 'Assign/revoke roles'),
    ('ADMIN_CONFIG_MANAGE', 'Manage platform config'),
    ('AUDIT_TRAIL_READ', 'Read audit logs'),
    ('SERVICE_INTERNAL', 'Internal service calls');

-- =============================================================================
-- ROLE_PERMISSIONS JOIN TABLE
-- =============================================================================
CREATE TABLE IF NOT EXISTS `role_permissions` (
    `role_id` BIGINT NOT NULL,
    `permission_id` BIGINT NOT NULL,
    PRIMARY KEY (`role_id`, `permission_id`),
    CONSTRAINT `fk_role_permissions_role` FOREIGN KEY (`role_id`) REFERENCES `roles` (`id`) ON DELETE CASCADE,
    CONSTRAINT `fk_role_permissions_permission` FOREIGN KEY (`permission_id`) REFERENCES `permissions` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- =============================================================================
-- DEFAULT ROLES WITH PERMISSIONS
-- =============================================================================
-- These will be populated by AuthService.initDefaultRoles() on startup
-- But we also insert them here for database-level completeness

-- ROLE_CUSTOMER
INSERT IGNORE INTO `roles` (`name`) VALUES ('ROLE_CUSTOMER');

-- ROLE_KYC_OFFICER
INSERT IGNORE INTO `roles` (`name`) VALUES ('ROLE_KYC_OFFICER');

-- ROLE_KYC_MANAGER
INSERT IGNORE INTO `roles` (`name`) VALUES ('ROLE_KYC_MANAGER');

-- ROLE_SUPPORT_AGENT
INSERT IGNORE INTO `roles` (`name`) VALUES ('ROLE_SUPPORT_AGENT');

-- ROLE_OPERATIONS_OFFICER
INSERT IGNORE INTO `roles` (`name`) VALUES ('ROLE_OPERATIONS_OFFICER');

-- ROLE_COMPLIANCE_OFFICER
INSERT IGNORE INTO `roles` (`name`) VALUES ('ROLE_COMPLIANCE_OFFICER');

-- ROLE_ADMIN
INSERT IGNORE INTO `roles` (`name`) VALUES ('ROLE_ADMIN');

-- ROLE_SERVICE
INSERT IGNORE INTO `roles` (`name`) VALUES ('ROLE_SERVICE');

-- ROLE_AUDITOR
INSERT IGNORE INTO `roles` (`name`) VALUES ('ROLE_AUDITOR');

-- Note: Role-permission assignments are managed by AuthService.initDefaultRoles()
-- which runs at application startup and populates the role_permissions table.