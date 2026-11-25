package com.barbellic.notification.internal.dto;

public record TelegramInitiateResponse(
    String linkUrl,
    long expiresInSeconds
) {
}
