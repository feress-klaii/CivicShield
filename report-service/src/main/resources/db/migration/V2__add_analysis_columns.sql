ALTER TABLE reports
    ADD COLUMN cluster_id       VARCHAR(64),
    ADD COLUMN abuse_risk_level VARCHAR(10);
