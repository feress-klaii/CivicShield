package com.civicshield.abuse.scoring;

/** The activity history cannot be read or written right now. */
public class ActivityStoreUnavailableException extends RuntimeException {

    public ActivityStoreUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
