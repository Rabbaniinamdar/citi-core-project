-- V3: Add resend_count to login_challenges
-- Adds resend_count column to track OTP resend attempts per challenge

--ALTER TABLE `login_challenges`
--    ADD COLUMN `resend_count` INT NOT NULL DEFAULT 0 AFTER `consumed_at`;