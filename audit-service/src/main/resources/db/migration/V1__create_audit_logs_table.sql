-- Audit Service schema migration
-- Creates the audit_logs table for persisting policy lifecycle events.
-- No foreign keys to Governance Service tables — the Audit Service is fully independent.

CREATE TABLE audit_logs (
    id          UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    event_type  VARCHAR(100) NOT NULL,
    policy_id   UUID         NOT NULL,
    actor       VARCHAR(255) NOT NULL,
    timestamp   TIMESTAMPTZ  NOT NULL
);
