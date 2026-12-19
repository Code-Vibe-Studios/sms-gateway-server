package com.codevibe.smsgateway.service;

/** Published inside the creating transaction; the push goes out only after that transaction commits. */
public record MessageQueuedEvent(String messageId) {
}
