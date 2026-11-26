package com.barbellic.notification.internal.adapter;

import java.util.List;

public record InlineKeyboardMarkup(
        List<List<InlineKeyboardButton>> inline_keyboard
) {
    public record InlineKeyboardButton(
            String text,
            String callback_data
    ) {}
}
