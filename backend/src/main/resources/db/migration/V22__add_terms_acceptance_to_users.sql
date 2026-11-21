-- V22: Add terms acceptance audit fields to users table
ALTER TABLE users
ADD COLUMN terms_accepted_at TIMESTAMPTZ,
ADD COLUMN terms_version VARCHAR(32);
