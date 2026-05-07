DROP TABLE IF EXISTS events CASCADE;

CREATE TABLE events (
    id          UUID         PRIMARY KEY,
    payload     JSONB        NOT NULL,
    type        VARCHAR(255) GENERATED ALWAYS AS (payload->>'type') STORED,
    status      VARCHAR(50)  NOT NULL,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_events_created_at ON events (created_at);
CREATE INDEX idx_events_type_created_at ON events (type, created_at DESC);
