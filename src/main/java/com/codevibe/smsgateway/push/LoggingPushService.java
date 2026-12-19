package com.codevibe.smsgateway.push;

import lombok.extern.slf4j.Slf4j;

@Slf4j
public class LoggingPushService implements PushService {

    @Override
    public void sendWakeUp(String fcmToken, String messageId) {
        log.info("Firebase not configured; skipping push for {} (phone will pick it up on heartbeat)", messageId);
    }
}
