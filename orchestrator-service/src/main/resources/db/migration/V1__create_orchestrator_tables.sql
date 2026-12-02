-- One row per agent action. status moves: STARTED -> COMPLETED / FAILED / DENIED / NO_BUDGET
CREATE TABLE actions (
    id             UUID         PRIMARY KEY,
    tenant_id      VARCHAR(64)  NOT NULL,
    agent_id       VARCHAR(64)  NOT NULL,
    tool           VARCHAR(128) NOT NULL,
    input          JSONB        NOT NULL DEFAULT '{}'::jsonb,
    status         VARCHAR(16)  NOT NULL
                   CHECK (status IN ('STARTED', 'COMPLETED', 'FAILED', 'DENIED', 'NO_BUDGET')),
    reservation_id UUID,
    estimated_cost BIGINT       NOT NULL CHECK (estimated_cost > 0),
    actual_cost    BIGINT,
    failure_reason VARCHAR(255),
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at     TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX idx_actions_tenant_created ON actions (tenant_id, created_at DESC);

-- Transactional outbox (used from the Kafka week). sent_at IS NULL = not sent yet.
CREATE TABLE outbox (
    id           UUID         PRIMARY KEY,
    aggregate_id UUID         NOT NULL,
    tenant_id    VARCHAR(64)  NOT NULL,   -- becomes the Kafka message key
    event_type   VARCHAR(64)  NOT NULL,
    payload      JSONB        NOT NULL,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    sent_at      TIMESTAMPTZ
);

-- The poller looks only at unsent rows, oldest first
CREATE INDEX idx_outbox_unsent ON outbox (created_at) WHERE sent_at IS NULL;
