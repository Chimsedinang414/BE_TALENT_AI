package com.searchjob.notification.dto;

import com.searchjob.notification.entity.NotificationPreferences;
import jakarta.validation.constraints.NotNull;

import java.util.Map;

public record NotificationPreferencesRequest(
        @NotNull Map<String, NotificationPreferences.Channels> preferences) {
}
