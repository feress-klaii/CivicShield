ALTER TABLE incidents
    ADD COLUMN reporter_user_id UUID;

ALTER TABLE incident_reports
    ADD COLUMN reporter_user_id UUID;

CREATE INDEX idx_incident_reports_incident_reporter
    ON incident_reports (incident_id, reporter_user_id);

CREATE TABLE citizen_notifications (
    id UUID PRIMARY KEY,
    recipient_user_id UUID NOT NULL,
    incident_id UUID NOT NULL REFERENCES incidents (id),
    status_change_id UUID NOT NULL REFERENCES incident_status_history (id),
    notification_type VARCHAR(40) NOT NULL
        CHECK (notification_type IN ('INCIDENT_IN_PROGRESS', 'INCIDENT_RESOLVED')),
    title VARCHAR(160) NOT NULL,
    message VARCHAR(500) NOT NULL,
    read_at TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uq_notification_status_change_recipient
        UNIQUE (status_change_id, recipient_user_id)
);

CREATE INDEX idx_notifications_recipient_created
    ON citizen_notifications (recipient_user_id, created_at DESC);
