package com.barbellic.notification;

import com.barbellic.TestcontainersConfiguration;
import com.barbellic.identity.internal.controller.AuthController;
import com.barbellic.identity.internal.repository.UserRepository;
import com.barbellic.identity.internal.security.CookieHelper;
import com.barbellic.notification.internal.adapter.TelegramCallbackCodec;
import com.barbellic.notification.internal.client.TelegramBotApiClient;
import com.barbellic.notification.internal.domain.ChannelType;
import com.barbellic.notification.internal.domain.NotificationConnection;
import com.barbellic.notification.internal.repository.NotificationConnectionRepository;
import com.barbellic.shared.event.AnomalyFeedbackEvent;
import com.barbellic.shared.event.InboundAthleteReplyEvent;
import com.barbellic.shared.event.ReplyChannel;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
    "barbellic.channels.telegram.enabled=true",
    "barbellic.channels.bot-username=BarbellicTestBot",
    "barbellic.channels.bot-token=test-bot-token",
    "barbellic.channels.webhook-secret=super-secret-webhook-token"
})
@AutoConfigureMockMvc
@RecordApplicationEvents
@Import(TestcontainersConfiguration.class)
class TelegramWebhookControllerIntegrationTest {

    private static final String SECRET_HEADER = "X-Telegram-Bot-Api-Secret-Token";
    private static final String VALID_SECRET = "super-secret-webhook-token";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private NotificationConnectionRepository connectionRepository;

    @Autowired
    private StringRedisTemplate redisTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ApplicationEvents applicationEvents;

    @MockitoBean
    private TelegramBotApiClient telegramBotApiClient;

    @BeforeEach
    void cleanState() {
        connectionRepository.deleteAll();
        userRepository.deleteAll();
        Set<String> tgKeys = redisTemplate.keys("tg:link:*");
        if (tgKeys != null && !tgKeys.isEmpty()) {
            redisTemplate.delete(tgKeys);
        }
        Set<String> authKeys = redisTemplate.keys("auth:*");
        if (authKeys != null && !authKeys.isEmpty()) {
            redisTemplate.delete(authKeys);
        }
    }

    private UUID registerUser(String email) throws Exception {
        var reg = new AuthController.RegisterRequest(email, "Athlete Test", "Password123!");
        MvcResult result = mockMvc.perform(post("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(reg)))
            .andExpect(status().isCreated())
            .andReturn();
        Cookie cookie = result.getResponse().getCookie(CookieHelper.ACCESS_COOKIE);
        assertThat(cookie).isNotNull();
        return userRepository.findByEmail(email).orElseThrow().getId();
    }

    @Test
    @DisplayName("POST /api/v1/webhooks/telegram: rejects missing or invalid secret token with 401")
    void webhook_missingOrWrongSecret_returns401() throws Exception {
        String payload = """
            {"update_id": 1000, "message": {"message_id": 1, "chat": {"id": 987654321}, "text": "hello"}}
            """;

        mockMvc.perform(post("/api/v1/webhooks/telegram")
                .contentType(MediaType.APPLICATION_JSON)
                .content(payload))
            .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/webhooks/telegram")
                .header(SECRET_HEADER, "wrong-secret")
                .contentType(MediaType.APPLICATION_JSON)
                .content(payload))
            .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("POST /api/v1/webhooks/telegram: /start {token} links account, consumes Redis key, and sends confirmation")
    void webhook_startCommand_linksAccountAndConfirms() throws Exception {
        UUID userId = registerUser("tg_webhook_link@barbellic.io");
        String token = "valid_link_token_123";
        redisTemplate.opsForValue().set("tg:link:" + token, userId.toString());

        String payload = """
            {
              "update_id": 1001,
              "message": {
                "message_id": 10,
                "chat": { "id": 555666777 },
                "text": "/start valid_link_token_123"
              }
            }
            """;

        mockMvc.perform(post("/api/v1/webhooks/telegram")
                .header(SECRET_HEADER, VALID_SECRET)
                .contentType(MediaType.APPLICATION_JSON)
                .content(payload))
            .andExpect(status().isOk());

        assertThat(redisTemplate.hasKey("tg:link:" + token)).isFalse();
        NotificationConnection conn = connectionRepository
            .findByUserIdAndChannelType(userId, ChannelType.TELEGRAM)
            .orElseThrow();
        assertThat(conn.getExternalIdentifier()).isEqualTo("555666777");
        assertThat(conn.isEnabled()).isTrue();

        ArgumentCaptor<TelegramBotApiClient.SendMessageRequest> reqCaptor =
            ArgumentCaptor.forClass(TelegramBotApiClient.SendMessageRequest.class);
        verify(telegramBotApiClient).sendMessage(eq("test-bot-token"), reqCaptor.capture());
        assertThat(reqCaptor.getValue().chatId()).isEqualTo("555666777");
        assertThat(reqCaptor.getValue().text()).contains("Connected");
    }

    @Test
    @DisplayName("POST /api/v1/webhooks/telegram: text reply from linked chat emits InboundAthleteReplyEvent")
    void webhook_textReply_emitsInboundAthleteReplyEvent() throws Exception {
        UUID userId = registerUser("tg_webhook_reply@barbellic.io");
        connectionRepository.save(new NotificationConnection(
            userId, ChannelType.TELEGRAM, "987654321", true, Instant.now()
        ));

        String payload = """
            {
              "update_id": 1002,
              "message": {
                "message_id": 42,
                "chat": { "id": 987654321 },
                "text": "Slept 4h, knee hurts"
              }
            }
            """;

        mockMvc.perform(post("/api/v1/webhooks/telegram")
                .header(SECRET_HEADER, VALID_SECRET)
                .contentType(MediaType.APPLICATION_JSON)
                .content(payload))
            .andExpect(status().isOk());

        var events = applicationEvents.stream(InboundAthleteReplyEvent.class).toList();
        assertThat(events).hasSize(1);
        InboundAthleteReplyEvent event = events.getFirst();
        assertThat(event.userId()).isEqualTo(userId);
        assertThat(event.channel()).isEqualTo(ReplyChannel.TELEGRAM);
        assertThat(event.rawText()).isEqualTo("Slept 4h, knee hurts");
        assertThat(event.externalMessageId()).isEqualTo("42");
        assertThat(event.relatedWorkoutId()).isNull();
    }

    @Test
    @DisplayName("POST /api/v1/webhooks/telegram: callback_query emits AnomalyFeedbackEvent, optional reply on real weight, and answers query")
    void webhook_callbackQuery_emitsFeedbackAndAnswersQuery() throws Exception {
        UUID userId = registerUser("tg_webhook_cb@barbellic.io");
        connectionRepository.save(new NotificationConnection(
            userId, ChannelType.TELEGRAM, "777888999", true, Instant.now()
        ));

        UUID workoutId = UUID.randomUUID();
        UUID exerciseId = UUID.randomUUID();
        String realWeightData = TelegramCallbackCodec.encode(workoutId, exerciseId, false);

        String payload = """
            {
              "update_id": 1003,
              "callback_query": {
                "id": "cb-123",
                "from": { "id": 777888999 },
                "message": { "message_id": 41, "chat": { "id": 777888999 } },
                "data": "%s"
              }
            }
            """.formatted(realWeightData);

        mockMvc.perform(post("/api/v1/webhooks/telegram")
                .header(SECRET_HEADER, VALID_SECRET)
                .contentType(MediaType.APPLICATION_JSON)
                .content(payload))
            .andExpect(status().isOk());

        var feedbackEvents = applicationEvents.stream(AnomalyFeedbackEvent.class).toList();
        assertThat(feedbackEvents).hasSize(1);
        assertThat(feedbackEvents.getFirst().userId()).isEqualTo(userId);
        assertThat(feedbackEvents.getFirst().workoutId()).isEqualTo(workoutId);
        assertThat(feedbackEvents.getFirst().exerciseId()).isEqualTo(exerciseId);
        assertThat(feedbackEvents.getFirst().confirmedAnomaly()).isFalse();

        var replyEvents = applicationEvents.stream(InboundAthleteReplyEvent.class).toList();
        assertThat(replyEvents).hasSize(1);
        assertThat(replyEvents.getFirst().relatedWorkoutId()).isEqualTo(workoutId);
        assertThat(replyEvents.getFirst().externalMessageId()).isEqualTo("cb:cb-123");

        ArgumentCaptor<TelegramBotApiClient.AnswerCallbackQueryRequest> answerCaptor =
            ArgumentCaptor.forClass(TelegramBotApiClient.AnswerCallbackQueryRequest.class);
        verify(telegramBotApiClient).answerCallbackQuery(eq("test-bot-token"), answerCaptor.capture());
        assertThat(answerCaptor.getValue().callback_query_id()).isEqualTo("cb-123");
    }
}
