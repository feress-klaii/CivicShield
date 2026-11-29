package com.civicshield.correlation.store;

import java.util.List;

public interface SummaryStore {

    /** Stored reports inside the latitude/longitude box, except the given report id. */
    List<StoredReport> findInBox(double minLat, double maxLat, double minLon, double maxLon,
                                 String excludeReportId);

    /** Stores the report only if its id is new. Returns true if it was inserted. */
    boolean insertIfAbsent(StoredReport report);

    /** Sets the cluster id only when the report has none yet. */
    void assignClusterIfAbsent(String reportId, String clusterId);
}