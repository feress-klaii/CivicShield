CREATE TABLE incidents (
    id UUID PRIMARY KEY,
    report_id UUID NOT NULL UNIQUE,
    category VARCHAR(40) NOT NULL,
    description VARCHAR(1000) NOT NULL,
    latitude DOUBLE PRECISION NOT NULL,
    longitude DOUBLE PRECISION NOT NULL,
    priority VARCHAR(10) NOT NULL,
    status VARCHAR(30) NOT NULL,
    cluster_id VARCHAR(100),
    abuse_risk_level VARCHAR(10) NOT NULL,
    work_order_state VARCHAR(30) NOT NULL,
    work_order_id VARCHAR(100),
    work_order_attempts INTEGER NOT NULL DEFAULT 0,
    last_work_order_attempt_at TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_incidents_status_created ON incidents (status, created_at);
CREATE INDEX idx_incidents_work_order_state ON incidents (work_order_state);

CREATE TABLE incident_status_history (
    id UUID PRIMARY KEY,
    incident_id UUID NOT NULL REFERENCES incidents (id),
    from_status VARCHAR(30),
    to_status VARCHAR(30) NOT NULL,
    changed_by VARCHAR(100) NOT NULL,
    note VARCHAR(500),
    changed_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_history_incident ON incident_status_history (incident_id, changed_at);