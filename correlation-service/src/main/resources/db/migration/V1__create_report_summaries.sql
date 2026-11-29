CREATE TABLE report_summaries (
    report_id   VARCHAR(64)      PRIMARY KEY,
    category    VARCHAR(50)      NOT NULL,
    description VARCHAR(1000)    NOT NULL,
    latitude    DOUBLE PRECISION NOT NULL,
    longitude   DOUBLE PRECISION NOT NULL,
    created_at  TIMESTAMP WITH TIME ZONE NOT NULL,
    cluster_id  VARCHAR(64)
);

-- The nearby search filters on a latitude/longitude box first.
CREATE INDEX idx_report_summaries_position ON report_summaries (latitude, longitude);