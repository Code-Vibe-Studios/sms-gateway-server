package com.codevibe.smsgateway.push;

public interface PushService {

    /** Wakes the phone. The payload carries only the message id; the OTP text travels over HTTPS. */
    void sendWakeUp(String fcmToken, String messageId) throws Exception;
}
