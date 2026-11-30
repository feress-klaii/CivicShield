ALTER TABLE reports
    ADD COLUMN incident_state           VARCHAR(20) NOT NULL DEFAULT 'AWAITING_CHECK',
    ADD COLUMN incident_attempts        INTEGER     NOT NULL DEFAULT 0,
    ADD COLUMN incident_last_attempt_at TIMESTAMP WITH TIME ZONE;

CREATE INDEX idx_reports_incident_state ON reports (incident_state, created_at);
