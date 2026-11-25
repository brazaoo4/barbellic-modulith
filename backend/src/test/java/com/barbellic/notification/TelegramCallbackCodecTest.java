package com.barbellic.notification;

import com.barbellic.notification.internal.adapter.TelegramCallbackCodec;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class TelegramCallbackCodecTest {

    @Test
    @DisplayName("encode and decode: round-trips confirmedAnomaly=true and false within 47 bytes (<= 64)")
    void encodeAndDecode_roundTripsWithinTelegramLimit() {
        UUID workoutId = UUID.randomUUID();
        UUID exerciseId = UUID.randomUUID();

        String confirmedPayload = TelegramCallbackCodec.encode(workoutId, exerciseId, true);
        String realWeightPayload = TelegramCallbackCodec.encode(workoutId, exerciseId, false);

        assertThat(confirmedPayload).startsWith("a:1:");
        assertThat(realWeightPayload).startsWith("a:0:");
        assertThat(confirmedPayload.getBytes(StandardCharsets.UTF_8).length).isEqualTo(47).isLessThanOrEqualTo(64);
        assertThat(realWeightPayload.getBytes(StandardCharsets.UTF_8).length).isEqualTo(47).isLessThanOrEqualTo(64);

        assertThat(TelegramCallbackCodec.decode(confirmedPayload))
            .contains(new TelegramCallbackCodec.DecodedCallback(workoutId, exerciseId, true));
        assertThat(TelegramCallbackCodec.decode(realWeightPayload))
            .contains(new TelegramCallbackCodec.DecodedCallback(workoutId, exerciseId, false));
    }

    @Test
    @DisplayName("decode: returns empty for null, wrong prefix, wrong length, or invalid base64")
    void decode_malformedInputs_returnsEmpty() {
        assertThat(TelegramCallbackCodec.decode(null)).isEmpty();
        assertThat(TelegramCallbackCodec.decode("")).isEmpty();
        assertThat(TelegramCallbackCodec.decode("b:1:" + "A".repeat(43))).isEmpty();
        assertThat(TelegramCallbackCodec.decode("a:1:too-short")).isEmpty();
        assertThat(TelegramCallbackCodec.decode("a:1:" + "!".repeat(43))).isEmpty();
    }
}
