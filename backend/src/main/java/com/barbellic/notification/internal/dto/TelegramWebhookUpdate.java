package com.barbellic.notification.internal.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import org.jspecify.annotations.Nullable;

public record TelegramWebhookUpdate(
    @JsonProperty("update_id") @Nullable Long updateId,
    @Nullable TelegramMessage message,
    @JsonProperty("callback_query") @Nullable TelegramCallbackQuery callbackQuery
) {
    public record TelegramMessage(
        @JsonProperty("message_id") @Nullable Long messageId,
        @Nullable TelegramChat chat,
        @Nullable String text
    ) {
        public record TelegramChat(
            @Nullable Long id
        ) {}
    }
    public record TelegramCallbackQuery(
        @Nullable String id,
        @Nullable TelegramUser from,
        @Nullable TelegramMessage message,
        @Nullable String data
    ) {
        public record TelegramUser(
            @Nullable Long id
        ) {}
    }
}
