-- Reporter history. The report text itself is never stored, only its hash.
CREATE TABLE report_activity (
    seq        BIGSERIAL    PRIMARY KEY,
    report_id  VARCHAR(64)  NOT NULL UNIQUE,
    user_id    VARCHAR(100) NOT NULL,
    text_hash  CHAR(64)     NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_report_activity_user ON report_activity (user_id, created_at);
