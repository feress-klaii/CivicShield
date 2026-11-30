-- Reports that were attached to an existing incident because they belong to the same cluster.
CREATE TABLE incident_reports (
    report_id UUID PRIMARY KEY,
    incident_id UUID NOT NULL REFERENCES incidents (id),
    linked_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_incident_reports_incident ON incident_reports (incident_id);
CREATE INDEX idx_incidents_cluster ON incidents (cluster_id);