package com.barbellic.notification;

import com.barbellic.TestcontainersConfiguration;
import com.barbellic.identity.internal.controller.AuthController;
import com.barbellic.identity.internal.repository.UserRepository;
import com.barbellic.identity.internal.security.CookieHelper;
import com.barbellic.notification.internal.domain.ChannelType;
import com.barbellic.notification.internal.domain.NotificationConnection;
import com.barbellic.notification.internal.dto.DiscordWebhookRequest;
import com.barbellic.notification.internal.repository.NotificationConnectionRepository;
import com.barbellic.notification.internal.service.NotificationConnectionService;
import com.barbellic.shared.crypto.AesGcmSecretEncryptor;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static com.barbellic.TestCsrfSupport.spaCsrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
    "barbellic.channels.telegram.enabled=true",
    "barbellic.channels.bot-username=@BarbellicTestBot"
})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class NotificationConnectionControllerIntegrationTest {

    private static final String VALID_DISCORD_WEBHOOK =
        "https://discord.com/api/webhooks/123456789012345678/abcdefghijklmnopqrstuvwxyz0123456789ABCDEF";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private NotificationConnectionRepository notificationConnectionRepository;

    @Autowired
    private NotificationConnectionService notificationConnectionService;

    @Autowired
    private StringRedisTemplate redisTemplate;

    @Autowired
    private AesGcmSecretEncryptor encryptor;

    @Autowired
    private ObjectMapper objectMapper;

    @BeforeEach
    void cleanState() {
        notificationConnectionRepository.deleteAll();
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

    private Cookie registerAndGetCookie(String email) throws Exception {
        var reg = new AuthController.RegisterRequest(email, "Athlete Test", "Password123!");
        MvcResult result = mockMvc.perform(post("/api/v1/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(reg)))
            .andExpect(status().isCreated())
            .andReturn();
        return result.getResponse().getCookie(CookieHelper.ACCESS_COOKIE);
    }

    @Test
    @DisplayName("Notification connection endpoints reject unauthenticated callers with 401")
    void unauthenticatedCalls_shouldReturn401() throws Exception {
        mockMvc.perform(post("/api/v1/connections/telegram/initiate").with(spaCsrf()))
            .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/connections/notifications"))
            .andExpect(status().isUnauthorized());
        mockMvc.perform(put("/api/v1/connections/discord")
                .with(spaCsrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new DiscordWebhookRequest(VALID_DISCORD_WEBHOOK))))
            .andExpect(status().isUnauthorized());
        mockMvc.perform(delete("/api/v1/connections/notifications/TELEGRAM").with(spaCsrf()))
            .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("POST /telegram/initiate stores Redis key with 10m TTL and completeTelegramLink consumes once + reassigns chatId")
    void telegramInitiateAndComplete_singleUseAndReassignment() throws Exception {
        Cookie user1Cookie = registerAndGetCookie("tg_user1@barbellic.io");
        UUID user1Id = userRepository.findByEmail("tg_user1@barbellic.io").orElseThrow().getId();

        MvcResult initResult1 = mockMvc.perform(post("/api/v1/connections/telegram/initiate").cookie(user1Cookie).with(spaCsrf()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.expiresInSeconds").value(600))
            .andReturn();

        JsonNode json1 = objectMapper.readTree(initResult1.getResponse().getContentAsString());
        String linkUrl1 = json1.get("linkUrl").asText();
        assertThat(linkUrl1).startsWith("https://t.me/BarbellicTestBot?start=");

        String token1 = linkUrl1.substring("https://t.me/BarbellicTestBot?start=".length());
        String redisKey1 = "tg:link:" + token1;
        assertThat(redisTemplate.opsForValue().get(redisKey1)).isEqualTo(user1Id.toString());
        Long ttl = redisTemplate.getExpire(redisKey1, TimeUnit.SECONDS);
        assertThat(ttl).isNotNull().isPositive().isLessThanOrEqualTo(600L);

        // First completion succeeds and deletes token
        assertThat(notificationConnectionService.completeTelegramLink(token1, "chat-42")).contains(user1Id);
        assertThat(redisTemplate.hasKey(redisKey1)).isFalse();
        // Replay is rejected
        assertThat(notificationConnectionService.completeTelegramLink(token1, "chat-42")).isEmpty();

        // Second user links the same chat_id -> old owner is unlinked
        Cookie user2Cookie = registerAndGetCookie("tg_user2@barbellic.io");
        UUID user2Id = userRepository.findByEmail("tg_user2@barbellic.io").orElseThrow().getId();

        MvcResult initResult2 = mockMvc.perform(post("/api/v1/connections/telegram/initiate").cookie(user2Cookie).with(spaCsrf()))
            .andExpect(status().isOk())
            .andReturn();
        String linkUrl2 = objectMapper.readTree(initResult2.getResponse().getContentAsString()).get("linkUrl").asText();
        String token2 = linkUrl2.substring("https://t.me/BarbellicTestBot?start=".length());

        assertThat(notificationConnectionService.completeTelegramLink(token2, "chat-42")).contains(user2Id);
        assertThat(notificationConnectionRepository.findByUserIdAndChannelType(user1Id, ChannelType.TELEGRAM)).isEmpty();
        assertThat(notificationConnectionRepository.findByUserIdAndChannelType(user2Id, ChannelType.TELEGRAM)).isPresent();
    }

    @Test
    @DisplayName("PUT /discord rejects SSRF URLs, encrypts valid URLs, GET /notifications hides secret, and DELETE scopes to caller")
    void discordConfigureListAndDelete_shouldValidateEncryptRedactAndScope() throws Exception {
        Cookie userCookie = registerAndGetCookie("discord_user@barbellic.io");
        UUID userId = userRepository.findByEmail("discord_user@barbellic.io").orElseThrow().getId();

        // Reject SSRF / non-Discord URLs
        mockMvc.perform(put("/api/v1/connections/discord")
                .cookie(userCookie)
                .with(spaCsrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(
                    new DiscordWebhookRequest("http://localhost:8080/api/webhooks/123456789012345678/abcdefghijklmnopqrstuvwxyz0123456789ABCDEF"))))
            .andExpect(status().isBadRequest());

        mockMvc.perform(put("/api/v1/connections/discord")
                .cookie(userCookie)
                .with(spaCsrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(
                    new DiscordWebhookRequest("https://evil.com/api/webhooks/123456789012345678/abcdefghijklmnopqrstuvwxyz0123456789ABCDEF"))))
            .andExpect(status().isBadRequest());

        // Accept valid Discord webhook URL
        mockMvc.perform(put("/api/v1/connections/discord")
                .cookie(userCookie)
                .with(spaCsrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new DiscordWebhookRequest(VALID_DISCORD_WEBHOOK))))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.channel").value("DISCORD"))
            .andExpect(jsonPath("$.connected").value(true))
            .andExpect(jsonPath("$.enabled").value(true));

        // Verify stored encrypted in PostgreSQL
        NotificationConnection saved = notificationConnectionRepository
            .findByUserIdAndChannelType(userId, ChannelType.DISCORD)
            .orElseThrow();
        assertThat(saved.getExternalIdentifier()).isNotBlank().isNotEqualTo(VALID_DISCORD_WEBHOOK);
        assertThat(encryptor.decrypt(saved.getExternalIdentifier())).isEqualTo(VALID_DISCORD_WEBHOOK);

        // Verify GET /notifications never leaks webhook URL or ciphertext
        MvcResult listResult = mockMvc.perform(get("/api/v1/connections/notifications").cookie(userCookie))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].channel").value("DISCORD"))
            .andExpect(jsonPath("$[0].connected").value(true))
            .andExpect(jsonPath("$[0].enabled").value(true))
            .andReturn();
        String listBody = listResult.getResponse().getContentAsString();
        assertThat(listBody).doesNotContain(VALID_DISCORD_WEBHOOK);
        assertThat(listBody).doesNotContain(saved.getExternalIdentifier());
        assertThat(listBody).doesNotContain("externalIdentifier");

        // Another user's DELETE should not remove caller's Discord connection
        Cookie otherCookie = registerAndGetCookie("other_user@barbellic.io");
        mockMvc.perform(delete("/api/v1/connections/notifications/DISCORD").cookie(otherCookie).with(spaCsrf()))
            .andExpect(status().isNoContent());
        assertThat(notificationConnectionRepository.findByUserIdAndChannelType(userId, ChannelType.DISCORD)).isPresent();

        // Caller's DELETE removes their own connection
        mockMvc.perform(delete("/api/v1/connections/notifications/discord").cookie(userCookie).with(spaCsrf()))
            .andExpect(status().isNoContent());
        assertThat(notificationConnectionRepository.findByUserIdAndChannelType(userId, ChannelType.DISCORD)).isEmpty();
    }
}
