-- Flyway migration V1: Create policies table
-- Feature: governance-policy-management
-- Validates: Requirement 1.4, 10.1

CREATE TABLE policies (
    id          UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    title       VARCHAR(255) NOT NULL,
    description TEXT         NOT NULL,
    status      VARCHAR(50)  NOT NULL DEFAULT 'DRAFT',
    created_by  VARCHAR(255) NOT NULL,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);
