-- V2__add_status_and_phone_to_users.sql
-- Add phone_number and account status fields to users table

ALTER TABLE users ADD phone_number VARCHAR(20) NULL;
ALTER TABLE users ADD status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE';

