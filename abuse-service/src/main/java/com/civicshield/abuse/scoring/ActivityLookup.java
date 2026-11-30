package com.civicshield.abuse.scoring;

/**
 * History of a pseudonymous reporter.
 */
public interface ActivityLookup {

    /** How many earlier reports from this user had the same text hash, within the window. */
    int sameTextCount(String userId, String textHash);

    /** How many reports this user sent in the last hour. */
    int recentReportCount(String userId);

    /**
     * Records the report, once per report id, and returns the history as it was
     * before that report. A retry therefore gets the same view and never counts itself.
     */
    default ActivityLookup observe(String reportId, String userId, String textHash) {
        return this;
    }

    ActivityLookup NONE = new ActivityLookup() {
        @Override
        public int sameTextCount(String userId, String textHash) {
            return 0;
        }

        @Override
        public int recentReportCount(String userId) {
            return 0;
        }
    };
}