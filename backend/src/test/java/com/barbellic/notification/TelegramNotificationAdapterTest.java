package com.barbellic.notification;

import com.barbellic.coach.event.CoachReportReadyEvent;
import com.barbellic.notification.internal.adapter.TelegramCallbackCodec;
import com.barbellic.notification.internal.adapter.TelegramNotificationAdapter;
import com.barbellic.notification.internal.client.TelegramBotApiClient;
import com.barbellic.notification.internal.config.NotificationProperties;
import com.barbellic.notification.internal.config.TelegramClientConfig;
import com.barbellic.notification.internal.domain.FormattedCoachMessage;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class TelegramNotificationAdapterTest {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private HttpServer server;
    private TelegramNotificationAdapter adapter;
    private final AtomicReference<String> capturedPath = new AtomicReference<>();
    private final AtomicReference<String> capturedBody = new AtomicReference<>();

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            capturedPath.set(exchange.getRequestURI().getPath());
            byte[] bytes = exchange.getRequestBody().readAllBytes();
            capturedBody.set(new String(bytes, StandardCharsets.UTF_8));
            byte[] response = "{\"ok\":true}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });
        server.start();

        String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
        var properties = new NotificationProperties(
            "BarbellicTestBot",
            "test-bot-token",
            "test-secret",
            5,
            new NotificationProperties.TelegramConfig(true, baseUrl),
            new NotificationProperties.DiscordConfig(false)
        );
        TelegramBotApiClient client = new TelegramClientConfig(properties).telegramClient();
        adapter = new TelegramNotificationAdapter(client, properties);
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    @Test
    @DisplayName("sendWorkoutAnalysis: sends chat_id, MarkdownV2, and inline_keyboard when anomalies exist")
    void sendWorkoutAnalysis_withAnomalies_sendsInlineKeyboard() throws Exception {
        UUID workoutId = UUID.randomUUID();
        UUID exerciseId = UUID.randomUUID();
        var anomaly = new CoachReportReadyEvent.AnomalyPrompt(
            exerciseId, 0, "Leg Press", 220.0, 140.0, 57.1
        );
        var message = new FormattedCoachMessage(
            UUID.randomUUID(),
            workoutId,
            "rep-1",
            "9200 kg volume | ACWR 1.08",
            false,
            "**Great session!**",
            List.of(anomaly),
            Instant.now()
        );

        adapter.sendWorkoutAnalysis("987654321", message);

        assertThat(capturedPath.get()).isEqualTo("/bottest-bot-token/sendMessage");
        JsonNode json = OBJECT_MAPPER.readTree(capturedBody.get());
        assertThat(json.get("chat_id").asText()).isEqualTo("987654321");
        assertThat(json.get("parse_mode").asText()).isEqualTo("MarkdownV2");
        assertThat(json.get("text").asText()).contains("Great session\\!");

        JsonNode row = json.get("reply_markup").get("inline_keyboard").get(0);
        assertThat(row).hasSize(2);
        String confirmedData = row.get(0).get("callback_data").asText();
        String realData = row.get(1).get("callback_data").asText();
        assertThat(TelegramCallbackCodec.decode(confirmedData))
            .contains(new TelegramCallbackCodec.DecodedCallback(workoutId, exerciseId, true));
        assertThat(TelegramCallbackCodec.decode(realData))
            .contains(new TelegramCallbackCodec.DecodedCallback(workoutId, exerciseId, false));
    }

    @Test
    @DisplayName("sendWorkoutAnalysis & sendSystemAlert: omits reply_markup when no anomalies exist")
    void sendWithoutAnomalies_omitsReplyMarkup() {
        var message = new FormattedCoachMessage(
            UUID.randomUUID(),
            UUID.randomUUID(),
            "rep-2",
            "8500 kg volume",
            true,
            null,
            List.of(),
            Instant.now()
        );

        adapter.sendWorkoutAnalysis("111222333", message);

        JsonNode workoutJson = OBJECT_MAPPER.readTree(capturedBody.get());
        assertThat(workoutJson.get("chat_id").asText()).isEqualTo("111222333");
        assertThat(workoutJson.has("reply_markup")).isFalse();

        adapter.sendSystemAlert("111222333", "HEVY_REAUTH_REQUIRED", "Reconnect Hevy!");

        JsonNode alertJson = OBJECT_MAPPER.readTree(capturedBody.get());
        assertThat(alertJson.get("chat_id").asText()).isEqualTo("111222333");
        assertThat(alertJson.get("parse_mode").asText()).isEqualTo("MarkdownV2");
        assertThat(alertJson.has("reply_markup")).isFalse();
    }
}
