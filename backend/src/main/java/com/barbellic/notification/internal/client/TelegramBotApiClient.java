package com.barbellic.notification.internal.client;

import com.barbellic.notification.internal.adapter.InlineKeyboardMarkup;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.service.annotation.HttpExchange;
import org.springframework.web.service.annotation.PostExchange;

@HttpExchange
public interface TelegramBotApiClient {
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record SendMessageRequest(
        @JsonProperty("chat_id") String chatId,
        String text,
        @Nullable String parse_mode,
        @Nullable InlineKeyboardMarkup reply_markup
    ) {}
    @JsonInclude(JsonInclude.Include.NON_NULL)
    record AnswerCallbackQueryRequest(
        String callback_query_id,
        @Nullable String text
    ) {}

    @PostExchange("/bot{token}/sendMessage")
    void sendMessage(
        @PathVariable String token,
        @RequestBody SendMessageRequest request
    );

    @PostExchange("/bot{token}/answerCallbackQuery")
    void answerCallbackQuery(
        @PathVariable String token,
        @RequestBody AnswerCallbackQueryRequest request
    );
}
