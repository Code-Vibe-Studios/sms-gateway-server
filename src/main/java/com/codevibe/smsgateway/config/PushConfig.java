package com.codevibe.smsgateway.config;

import com.codevibe.smsgateway.push.FirebasePushService;
import com.codevibe.smsgateway.push.LoggingPushService;
import com.codevibe.smsgateway.push.PushService;
import java.io.IOException;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class PushConfig {

    /** Real Firebase push when credentials are configured; otherwise a logging stub (the phone then relies on heartbeat polling). */
    @Bean
    PushService pushService(GatewayProperties props) throws IOException {
        String path = props.firebaseCredentialsPath();
        if (path == null || path.isBlank()) {
            return new LoggingPushService();
        }
        return new FirebasePushService(path);
    }
}
