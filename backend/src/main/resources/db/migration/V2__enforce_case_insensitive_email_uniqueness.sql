-- V2__enforce_case_insensitive_email_uniqueness.sql
-- Enforce case-insensitive email uniqueness for app_users

CREATE UNIQUE INDEX uq_app_users_email_lower ON app_users (LOWER(email));
