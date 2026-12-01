package com.searchjob.notification.dto;

import com.searchjob.notification.entity.NotificationPreferences;

import java.util.Map;

public record NotificationPreferencesResponse(Map<String, NotificationPreferences.Channels> preferences) {
}
