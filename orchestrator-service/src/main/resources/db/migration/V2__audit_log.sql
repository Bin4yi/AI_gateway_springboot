CREATE TABLE audit_log (
                           event_id    UUID PRIMARY KEY,
                           seq         BIGSERIAL NOT NULL,
                           tenant_id   VARCHAR(128) NOT NULL,
                           event_type  VARCHAR(64) NOT NULL,
                           payload     JSONB NOT NULL,
                           received_at TIMESTAMPTZ NOT NULL DEFAULT now(),
                           prev_hash   CHAR(64) NOT NULL,
                           curr_hash   CHAR(64) NOT NULL
);

CREATE INDEX idx_audit_log_tenant_seq ON audit_log (tenant_id, seq);
CREATE INDEX idx_audit_log_tenant_received ON audit_log (tenant_id, received_at);