package com.searchjob.notification.security;

import io.jsonwebtoken.Claims;

public record NotificationPrincipal(String userId, Claims claims) {}

