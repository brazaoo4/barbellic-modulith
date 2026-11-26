package com.barbellic.notification;

import com.barbellic.coach.event.CoachReportReadyEvent;
import com.barbellic.notification.internal.adapter.DiscordNotificationAdapter;
import com.barbellic.notification.internal.domain.ChannelType;
import com.barbellic.notification.internal.domain.FormattedCoachMessage;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.web.client.RestClient;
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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DiscordNotificationAdapterTest {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private HttpServer server;
    private String webhookUrl;
    private DiscordNotificationAdapter adapter;
    private final AtomicReference<String> capturedBody = new AtomicReference<>();

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/webhooks/123456789012345678/token", exchange -> {
            capturedBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
        });
        server.start();
        webhookUrl = "http://127.0.0.1:" + server.getAddress().getPort() + "/api/webhooks/123456789012345678/token";
        adapter = DiscordNotificationAdapter.withRestClientAndValidator(RestClient.builder().build(), _ -> true);
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    @Test
    @DisplayName("sendWorkoutAnalysis: sends Discord embed JSON with fields and enforces Discord size limits")
    void sendWorkoutAnalysis_sendsEmbedWithinDiscordLimits() {
        var anomaly = new CoachReportReadyEvent.AnomalyPrompt(
            UUID.randomUUID(), 0, "Leg Press", 220.0, 140.0, 57.1
        );
        var message = new FormattedCoachMessage(
            UUID.randomUUID(),
            UUID.randomUUID(),
            "rep-1",
            "S".repeat(1500),
            false,
            "A".repeat(5000),
            List.of(anomaly),
            Instant.parse("2026-11-26T12:00:00Z")
        );

        adapter.sendWorkoutAnalysis(webhookUrl, message);

        JsonNode json = OBJECT_MAPPER.readTree(capturedBody.get());
        assertThat(json.get("username").asText()).isEqualTo("Barbellic Coach");
        JsonNode embed = json.get("embeds").get(0);
        assertThat(embed.get("title").asText()).isEqualTo("Workout Coaching Report");
        assertThat(embed.get("title").asText().length()).isLessThanOrEqualTo(256);
        assertThat(embed.get("description").asText().length()).isLessThanOrEqualTo(4096);
        assertThat(embed.get("description").asText()).endsWith("...");
        assertThat(embed.get("color").asInt()).isEqualTo(15844367);
        assertThat(embed.get("fields")).hasSize(2);
        assertThat(embed.get("fields").get(0).get("value").asText().length()).isLessThanOrEqualTo(1024);
        assertThat(embed.get("fields").get(1).get("name").asText()).isEqualTo("Flagged Outliers");

        int totalEmbedChars = embed.get("title").asText().length()
            + embed.get("description").asText().length()
            + embed.get("fields").get(0).get("name").asText().length()
            + embed.get("fields").get(0).get("value").asText().length()
            + embed.get("fields").get(1).get("name").asText().length()
            + embed.get("fields").get(1).get("value").asText().length();
        assertThat(totalEmbedChars).isLessThanOrEqualTo(6000);
    }

    @Test
    @DisplayName("DiscordMessageFormatter: enforces combined 6000-character Discord embed limit when description and fields are huge")
    void sendWorkoutAnalysis_enforcesCombined6000CharBudget() {
        List<CoachReportReadyEvent.AnomalyPrompt> manyAnomalies = java.util.stream.IntStream.range(0, 20)
            .mapToObj(i -> new CoachReportReadyEvent.AnomalyPrompt(
                UUID.randomUUID(), i, "Very Long Cable Exercise Title #" + i, 200.0, 100.0, 100.0
            ))
            .toList();
        var message = new FormattedCoachMessage(
            UUID.randomUUID(),
            UUID.randomUUID(),
            "rep-big",
            "S".repeat(1200),
            false,
            "D".repeat(6000),
            manyAnomalies,
            Instant.parse("2026-11-26T12:00:00Z")
        );

        adapter.sendWorkoutAnalysis(webhookUrl, message);

        JsonNode embed = OBJECT_MAPPER.readTree(capturedBody.get()).get("embeds").get(0);
        int totalChars = embed.get("title").asText().length() + embed.get("description").asText().length();
        for (JsonNode field : embed.get("fields")) {
            totalChars += field.get("name").asText().length() + field.get("value").asText().length();
        }
        assertThat(totalChars).isLessThanOrEqualTo(6000);
    }

    @Test
    @DisplayName("postWebhook: default constructor enforces defense-in-depth Discord URL validation")
    void postWebhook_defaultValidator_rejectsLocalhostAndNonDiscordUrls() {
        var strictAdapter = new DiscordNotificationAdapter();
        var msg = new FormattedCoachMessage(
            UUID.randomUUID(), UUID.randomUUID(), "rep-1", "Summary", true, null, List.of(), Instant.now()
        );

        assertThatThrownBy(() -> strictAdapter.sendWorkoutAnalysis(webhookUrl, msg))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("Invalid Discord webhook URL");
        assertThatThrownBy(() -> strictAdapter.sendSystemAlert("https://evil.com/api/webhooks/123456789012345678/token1234567890123456789012345678901234567890", "CODE", "Alert"))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("Invalid Discord webhook URL");
    }

    @Test
    @DisplayName("sendSystemAlert: sends red embed without fields")
    void sendSystemAlert_sendsRedEmbed() {
        adapter.sendSystemAlert(webhookUrl, "HEVY_REAUTH_REQUIRED", "Reconnect Hevy in Settings");

        JsonNode embed = OBJECT_MAPPER.readTree(capturedBody.get()).get("embeds").get(0);
        assertThat(embed.get("title").asText()).isEqualTo("System Alert: HEVY_REAUTH_REQUIRED");
        assertThat(embed.get("description").asText()).isEqualTo("Reconnect Hevy in Settings");
        assertThat(embed.get("color").asInt()).isEqualTo(15158332);
        assertThat(embed.has("fields")).isFalse();
    }

    @Test
    @DisplayName("@ConditionalOnProperty: DiscordNotificationAdapter registers only when discord.enabled=true")
    void conditionalOnProperty_registersOnlyWhenEnabled() {
        var runner = new ApplicationContextRunner()
            .withUserConfiguration(DiscordNotificationAdapter.class);

        runner.withPropertyValues("barbellic.channels.discord.enabled=false")
            .run(ctx -> assertThat(ctx).doesNotHaveBean(DiscordNotificationAdapter.class));

        runner.withPropertyValues("barbellic.channels.discord.enabled=true")
            .run(ctx -> {
                assertThat(ctx).hasSingleBean(DiscordNotificationAdapter.class);
                assertThat(ctx.getBean(DiscordNotificationAdapter.class).supports()).isEqualTo(ChannelType.DISCORD);
            });
    }
}
