package com.codevibe.smsgateway.push;

import com.google.auth.oauth2.GoogleCredentials;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.messaging.AndroidConfig;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.Message;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;

public class FirebasePushService implements PushService {

    private final FirebaseMessaging messaging;

    public FirebasePushService(String credentialsPath) throws IOException {
        try (InputStream in = new FileInputStream(credentialsPath)) {
            FirebaseOptions options = FirebaseOptions.builder()
                    .setCredentials(GoogleCredentials.fromStream(in))
                    .build();
            FirebaseApp app = FirebaseApp.getApps().isEmpty()
                    ? FirebaseApp.initializeApp(options)
                    : FirebaseApp.getInstance();
            this.messaging = FirebaseMessaging.getInstance(app);
        }
    }

    @Override
    public void sendWakeUp(String fcmToken, String messageId) throws Exception {
        if (fcmToken == null || fcmToken.isBlank()) {
            throw new IllegalStateException("Device has no FCM token registered");
        }
        Message message = Message.builder()
                .setToken(fcmToken)
                .putData("message_id", messageId)
                .setAndroidConfig(AndroidConfig.builder()
                        .setPriority(AndroidConfig.Priority.HIGH)
                        .setTtl(120_000L)
                        .build())
                .build();
        messaging.send(message);
    }
}
