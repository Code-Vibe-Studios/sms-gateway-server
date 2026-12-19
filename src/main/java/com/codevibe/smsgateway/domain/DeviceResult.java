package com.codevibe.smsgateway.domain;

import com.fasterxml.jackson.annotation.JsonCreator;

/** What the phone reports back for a job. */
public enum DeviceResult {
    SENT, DELIVERED, FAILED;

    @JsonCreator
    public static DeviceResult from(String value) {
        return valueOf(value.trim().toUpperCase());
    }
}
