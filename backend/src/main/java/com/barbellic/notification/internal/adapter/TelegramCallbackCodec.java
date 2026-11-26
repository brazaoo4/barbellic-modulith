package com.barbellic.notification.internal.adapter;

import org.jspecify.annotations.Nullable;

import java.nio.ByteBuffer;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

public final class TelegramCallbackCodec {

    private static final String PREFIX_CONFIRMED = "a:1:";
    private static final String PREFIX_REAL_WEIGHT = "a:0:";
    private static final int PAYLOAD_BYTES = 32; // 2 UUIDs * 16 bytes
    private static final int ENCODED_B64_LENGTH = 43; // ceil(32 * 4 / 3) without '=' padding

    public record DecodedCallback(
        UUID workoutId,
        UUID exerciseId,
        boolean confirmedAnomaly
    ) {
    }

    private TelegramCallbackCodec() {
    }

    public static String encode(UUID workoutId, UUID exerciseId, boolean confirmedAnomaly) {
        ByteBuffer buffer = ByteBuffer.allocate(PAYLOAD_BYTES)
            .putLong(workoutId.getMostSignificantBits())
            .putLong(workoutId.getLeastSignificantBits())
            .putLong(exerciseId.getMostSignificantBits())
            .putLong(exerciseId.getLeastSignificantBits());

        String encoded = Base64.getUrlEncoder()
            .withoutPadding()
            .encodeToString(buffer.array());

        String prefix = confirmedAnomaly ? PREFIX_CONFIRMED : PREFIX_REAL_WEIGHT;
        return prefix + encoded; // Always 47 ASCII bytes (<= Telegram's 64-byte limit)
    }

    public static Optional<DecodedCallback> decode(@Nullable String callbackData) {
        if (callbackData == null) {
            return Optional.empty();
        }

        boolean confirmedAnomaly;
        if (callbackData.startsWith(PREFIX_CONFIRMED)) {
            confirmedAnomaly = true;
        } else if (callbackData.startsWith(PREFIX_REAL_WEIGHT)) {
            confirmedAnomaly = false;
        } else {
            return Optional.empty();
        }

        String b64 = callbackData.substring(PREFIX_CONFIRMED.length());
        if (b64.length() != ENCODED_B64_LENGTH) {
            return Optional.empty();
        }

        byte[] decoded;
        try {
            decoded = Base64.getUrlDecoder().decode(b64);
        } catch (IllegalArgumentException ex) {
            return Optional.empty();
        }

        if (decoded.length != PAYLOAD_BYTES) {
            return Optional.empty();
        }

        ByteBuffer buffer = ByteBuffer.wrap(decoded);
        UUID workoutId = new UUID(buffer.getLong(), buffer.getLong());
        UUID exerciseId = new UUID(buffer.getLong(), buffer.getLong());
        return Optional.of(new DecodedCallback(workoutId, exerciseId, confirmedAnomaly));
    }
}