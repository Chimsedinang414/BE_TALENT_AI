package com.searchjob.application.infrastructure.configuration;

import com.cloudinary.Cloudinary;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import java.util.Map;

@Configuration
public class StorageConfig {
    @Bean Cloudinary cloudinary(@Value("${cloudinary.cloud-name:}") String cloudName,
            @Value("${cloudinary.api-key:}") String apiKey, @Value("${cloudinary.api-secret:}") String apiSecret,
            @Value("${app.storage.enabled:true}") boolean enabled) {
        if (enabled && (cloudName.isBlank() || apiKey.isBlank() || apiSecret.isBlank()))
            throw new IllegalArgumentException("Cloudinary credentials are required for application CV snapshots");
        return new Cloudinary(Map.of("cloud_name", cloudName, "api_key", apiKey, "api_secret", apiSecret,
                "secure", true, "timeout", 6000));
    }
}
