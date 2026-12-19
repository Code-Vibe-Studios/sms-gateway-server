package com.codevibe.smsgateway.domain;

import com.fasterxml.jackson.annotation.JsonValue;

public enum MessageStatus {
    QUEUED, DISPATCHED, SENT, DELIVERED, FAILED, EXPIRED;

    @JsonValue
    public String json() {
        return name().toLowerCase();
    }

    public boolean isActive() {
        return this == QUEUED || this == DISPATCHED;
    }
}
