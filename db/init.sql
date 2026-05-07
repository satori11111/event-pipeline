-- Schema for the events service.
-- Notes:
--   * payload is jsonb so we can index/aggregate by inner fields cheaply.
--   * type is a stored generated column extracted from payload->>'type'.
--     Lets the read API filter by type and the stats endpoint group by type
--     using a regular b-tree index instead of scanning every row.
--   * created_at uses TIMESTAMPTZ — ISO-8601 inputs from clients carry
--     offsets, and we never want silent loss of timezone information.

CREATE TABLE IF NOT EXISTS events (
    id          UUID         PRIMARY KEY,
    payload     JSONB        NOT NULL,
    type        VARCHAR(255) GENERATED ALWAYS AS (payload->>'type') STORED,
    status      VARCHAR(50)  NOT NULL,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_events_created_at ON events (created_at);
CREATE INDEX IF NOT EXISTS idx_events_type_created_at ON events (type, created_at DESC);
