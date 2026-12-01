ALTER TABLE reports
    ADD COLUMN abuse_attempts        INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN abuse_last_attempt_at TIMESTAMP WITH TIME ZONE;
