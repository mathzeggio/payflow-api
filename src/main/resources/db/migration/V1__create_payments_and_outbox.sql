-- Payments are the system of record. Money is stored in minor units
-- (centavos/cents) as BIGINT to avoid floating point and scale surprises.
CREATE TABLE payments (
    id                  UUID PRIMARY KEY,
    idempotency_key     VARCHAR(128) NOT NULL,
    request_fingerprint VARCHAR(64)  NOT NULL,
    payer_id            VARCHAR(128) NOT NULL,
    payee_id            VARCHAR(128) NOT NULL,
    amount_minor        BIGINT       NOT NULL CHECK (amount_minor > 0),
    currency            VARCHAR(3)   NOT NULL CHECK (currency IN ('BRL', 'USD')),
    status              VARCHAR(32)  NOT NULL,
    failure_reason      VARCHAR(255),
    description         VARCHAR(255),
    version             BIGINT       NOT NULL DEFAULT 0,
    created_at          TIMESTAMP    NOT NULL,
    updated_at          TIMESTAMP    NOT NULL,
    CONSTRAINT uk_payments_idempotency_key UNIQUE (idempotency_key)
);

CREATE INDEX idx_payments_status_created_at ON payments (status, created_at DESC);
CREATE INDEX idx_payments_created_at ON payments (created_at DESC);

-- Transactional outbox: written in the same transaction as the payment state
-- change, relayed to Kafka afterwards. published_at IS NULL means pending.
CREATE TABLE outbox_events (
    id            UUID PRIMARY KEY,
    aggregate_id  UUID         NOT NULL,
    event_type    VARCHAR(64)  NOT NULL,
    payload       TEXT         NOT NULL,
    attempts      INT          NOT NULL DEFAULT 0,
    created_at    TIMESTAMP    NOT NULL,
    published_at  TIMESTAMP
);

-- Partial-style polling index: the relay only ever scans unpublished rows.
CREATE INDEX idx_outbox_unpublished ON outbox_events (published_at, created_at);
CREATE INDEX idx_outbox_aggregate ON outbox_events (aggregate_id);
