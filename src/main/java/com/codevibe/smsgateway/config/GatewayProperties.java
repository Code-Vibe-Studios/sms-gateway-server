package com.codevibe.smsgateway.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties(prefix = "gateway")
public record GatewayProperties(
        String adminToken,
        String firebaseCredentialsPath,
        @DefaultValue("120") int defaultTtlSeconds,
        @DefaultValue("180") int deviceOfflineSeconds,
        @DefaultValue("3") int maxAttempts,
        @DefaultValue("10") int ackTimeoutSeconds,
        @DefaultValue("30") int dispatchedTimeoutSeconds,
        @DefaultValue("5") int numberLimit,
        @DefaultValue("10") int numberLimitWindowMinutes,
        @DefaultValue("3600") int bodyRetentionSeconds,
        @DefaultValue("5") int webhookMaxAttempts,
        @DefaultValue("60") int webhookSentGraceSeconds,
        @DefaultValue("3") int failureStreakAlert,
        @DefaultValue("") String telegramBotToken,
        @DefaultValue("") String telegramChatId,
        @DefaultValue("") String alertEmailTo,
        @DefaultValue("") String alertEmailFrom) {
}
