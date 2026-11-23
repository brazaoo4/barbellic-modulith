package com.barbellic.coach.internal.service;

import com.barbellic.coach.event.AiProviderType;
import com.barbellic.coach.internal.config.CoachAiProperties;
import com.barbellic.coach.internal.domain.AiCoachSettingsDocument;
import com.barbellic.coach.internal.llm.ActiveLlmConfig;
import com.barbellic.coach.internal.llm.LlmProviderPort;
import com.barbellic.coach.internal.repository.AiCoachSettingsRepository;
import com.barbellic.shared.crypto.AesGcmSecretEncryptor;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class AiCoachSettingsService {

    private static final Pattern VALID_MODEL_PATTERN = Pattern.compile("^[a-zA-Z0-9._:/-]{1,100}$");

    private final AiCoachSettingsRepository settingsRepository;
    private final AesGcmSecretEncryptor encryptor;
    private final CoachAiProperties properties;
    private final LlmProviderPort llmProviderPort;
    private final Clock clock;

    public enum SettingsSource {
        ENV_DEFAULT,
        ADMIN_UI_OVERRIDE
    }

    public record SettingsView(
        AiProviderType provider,
        @Nullable String modelName,
        boolean hasApiKey,
        SettingsSource source,
        @Nullable Instant updatedAt
    ) {}

    @Autowired
    public AiCoachSettingsService(
        AiCoachSettingsRepository settingsRepository,
        AesGcmSecretEncryptor encryptor,
        CoachAiProperties properties,
        LlmProviderPort llmProviderPort
    ) {
        this(settingsRepository, encryptor, properties, llmProviderPort, Clock.systemUTC());
    }

    public AiCoachSettingsService(
        AiCoachSettingsRepository settingsRepository,
        AesGcmSecretEncryptor encryptor,
        CoachAiProperties properties,
        LlmProviderPort llmProviderPort,
        Clock clock
    ) {
        this.settingsRepository = settingsRepository;
        this.encryptor = encryptor;
        this.properties = properties;
        this.llmProviderPort = llmProviderPort;
        this.clock = clock;
    }

    public SettingsView getEffectiveSettingsView() {
        Optional<AiCoachSettingsDocument> overrideOpt = settingsRepository.findById(AiCoachSettingsDocument.GLOBAL_ID);
        if (overrideOpt.isPresent()) {
            var doc = overrideOpt.get();
            return new SettingsView(
                doc.provider(),
                effectiveModelOrNull(doc.provider(), doc.modelName()),
                doc.encryptedApiKey() != null && !doc.encryptedApiKey().isBlank(),
                SettingsSource.ADMIN_UI_OVERRIDE,
                doc.updatedAt()
            );
        }

        AiProviderType envProvider = properties.effectiveProvider();
        return new SettingsView(
            envProvider,
            effectiveModelOrNull(envProvider, properties.model()),
            properties.apiKey() != null && !properties.apiKey().isBlank(),
            SettingsSource.ENV_DEFAULT,
            null
        );
    }

    public SettingsView updateGlobalOverride(
        UUID adminUserId,
        @Nullable AiProviderType provider,
        @Nullable String rawModelName,
        @Nullable String rawApiKey
    ) {
        if (provider == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "provider is required");
        }

        String normalizedModel = normalizeModelName(provider, rawModelName);
        AiCoachSettingsDocument existing = settingsRepository.findById(AiCoachSettingsDocument.GLOBAL_ID).orElse(null);
        String encryptedKey = resolveEncryptedKey(provider, rawApiKey, existing);

        AiCoachSettingsDocument saved = settingsRepository.save(AiCoachSettingsDocument.global(
            provider,
            normalizedModel,
            encryptedKey,
            adminUserId,
            Instant.now(clock)
        ));
        llmProviderPort.invalidateCache();

        return new SettingsView(
            saved.provider(),
            effectiveModelOrNull(saved.provider(), saved.modelName()),
            saved.encryptedApiKey() != null && !saved.encryptedApiKey().isBlank(),
            SettingsSource.ADMIN_UI_OVERRIDE,
            saved.updatedAt()
        );
    }

    public void resetToEnvDefaults() {
        settingsRepository.deleteById(AiCoachSettingsDocument.GLOBAL_ID);
        llmProviderPort.invalidateCache();
    }

    public Optional<ActiveLlmConfig> resolveActiveConfig() {
        Optional<AiCoachSettingsDocument> overrideOpt = settingsRepository.findById(AiCoachSettingsDocument.GLOBAL_ID);
        if (overrideOpt.isPresent()) {
            var doc = overrideOpt.get();
            return buildActiveConfig(
                doc.provider(),
                doc.modelName(),
                doc.encryptedApiKey() != null ? encryptor.decrypt(doc.encryptedApiKey()) : null
            );
        }
        return buildActiveConfig(
            properties.effectiveProvider(),
            properties.model(),
            properties.apiKey()
        );
    }

    private Optional<ActiveLlmConfig> buildActiveConfig(
        AiProviderType provider,
        @Nullable String configuredModel,
        @Nullable String rawKey
    ) {
        return switch (provider) {
            case PROMPT_PACK_ONLY -> Optional.empty();
            case OLLAMA -> Optional.of(new ActiveLlmConfig(
                AiProviderType.OLLAMA,
                properties.ollama().baseUrl(),
                effectiveModelOrDefault(configuredModel, properties.ollama().defaultModel()),
                null
            ));
            case GROQ -> {
                if (rawKey == null || rawKey.isBlank()) {
                    yield Optional.empty();
                }
                yield Optional.of(new ActiveLlmConfig(
                    AiProviderType.GROQ,
                    properties.groq().baseUrl(),
                    effectiveModelOrDefault(configuredModel, properties.groq().defaultModel()),
                    rawKey.trim()
                ));
            }
            case OPENAI -> {
                if (rawKey == null || rawKey.isBlank()) {
                    yield Optional.empty();
                }
                yield Optional.of(new ActiveLlmConfig(
                    AiProviderType.OPENAI,
                    properties.openai().baseUrl(),
                    effectiveModelOrDefault(configuredModel, properties.openai().defaultModel()),
                    rawKey.trim()
                ));
            }
            case GEMINI -> {
                if (rawKey == null || rawKey.isBlank()) {
                    yield Optional.empty();
                }
                yield Optional.of(new ActiveLlmConfig(
                    AiProviderType.GEMINI,
                    properties.gemini().baseUrl(),
                    effectiveModelOrDefault(configuredModel, properties.gemini().defaultModel()),
                    rawKey.trim()
                ));
            }
        };
    }

    private @Nullable String normalizeModelName(AiProviderType provider, @Nullable String rawModelName) {
        if (provider == AiProviderType.PROMPT_PACK_ONLY) {
            return null;
        }
        if (rawModelName == null || rawModelName.isBlank()) {
            return defaultModelFor(provider);
        }
        String trimmed = rawModelName.trim();
        if (!VALID_MODEL_PATTERN.matcher(trimmed).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid modelName format");
        }
        return trimmed;
    }

    private @Nullable String resolveEncryptedKey(
        AiProviderType provider,
        @Nullable String rawApiKey,
        @Nullable AiCoachSettingsDocument existingOverride
    ) {
        if (provider == AiProviderType.PROMPT_PACK_ONLY || provider == AiProviderType.OLLAMA) {
            return null;
        }
        if (rawApiKey != null && !rawApiKey.isBlank()) {
            return encryptor.encrypt(rawApiKey.trim());
        }
        if (existingOverride != null
            && existingOverride.provider() == provider
            && existingOverride.encryptedApiKey() != null
            && !existingOverride.encryptedApiKey().isBlank()) {
            return existingOverride.encryptedApiKey();
        }
        if (properties.effectiveProvider() == provider
            && properties.apiKey() != null
            && !properties.apiKey().isBlank()) {
            return encryptor.encrypt(properties.apiKey().trim());
        }
        throw new ResponseStatusException(
            HttpStatus.BAD_REQUEST,
            "apiKey is required when configuring " + provider
        );
    }

    private @Nullable String effectiveModelOrNull(AiProviderType provider, @Nullable String configuredModel) {
        if (provider == AiProviderType.PROMPT_PACK_ONLY) {
            return null;
        }
        String fallback = defaultModelFor(provider);
        return (configuredModel != null && !configuredModel.isBlank()) ? configuredModel : fallback;
    }

    private @Nullable String defaultModelFor(AiProviderType provider) {
        return switch (provider) {
            case OLLAMA -> properties.ollama().defaultModel();
            case GROQ -> properties.groq().defaultModel();
            case OPENAI -> properties.openai().defaultModel();
            case GEMINI -> properties.gemini().defaultModel();
            case PROMPT_PACK_ONLY -> null;
        };
    }

    private static String effectiveModelOrDefault(@Nullable String savedModel, String defaultModel) {
        return (savedModel != null && !savedModel.isBlank()) ? savedModel : defaultModel;
    }
}
