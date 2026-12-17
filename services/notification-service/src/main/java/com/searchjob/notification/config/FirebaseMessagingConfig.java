package com.searchjob.notification.config;

import com.google.auth.oauth2.ServiceAccountCredentials;
import com.google.firebase.FirebaseApp;
import com.google.firebase.FirebaseOptions;
import com.google.firebase.messaging.FirebaseMessaging;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.io.ByteArrayInputStream;
import java.util.Base64;

@Configuration
public class FirebaseMessagingConfig {
    @Bean(destroyMethod = "delete")
    @ConditionalOnProperty(name = "firebase.enabled", havingValue = "true")
    public FirebaseApp firebaseApp(@Value("${firebase.service-account-base64}") String credentialsBase64) throws Exception {
        if (credentialsBase64.isBlank()) {
            throw new IllegalStateException("FIREBASE_SERVICE_ACCOUNT_BASE64 is required when FIREBASE_ENABLED=true");
        }
        byte[] json = Base64.getDecoder().decode(credentialsBase64.strip());
        FirebaseOptions options = FirebaseOptions.builder()
                .setCredentials(ServiceAccountCredentials.fromStream(new ByteArrayInputStream(json)))
                .build();
        return FirebaseApp.initializeApp(options, "notification-service");
    }

    @Bean
    @ConditionalOnProperty(name = "firebase.enabled", havingValue = "true")
    public FirebaseMessaging firebaseMessaging(FirebaseApp firebaseApp) {
        return FirebaseMessaging.getInstance(firebaseApp);
    }
}
