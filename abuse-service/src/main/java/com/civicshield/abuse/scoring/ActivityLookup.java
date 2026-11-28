package com.civicshield.abuse.scoring;

/**
 * History of a pseudonymous reporter. The first implementation knows nothing;
 * a PostgreSQL implementation replaces it later.
 */
public interface ActivityLookup {

    /** How many earlier reports from this user had the same text hash, within the window. */
    int sameTextCount(String userId, String textHash);

    /** How many reports this user sent in the last hour. */
    int recentReportCount(String userId);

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