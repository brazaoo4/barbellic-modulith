package com.barbellic.notification.internal.config;

import com.barbellic.notification.internal.client.TelegramBotApiClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.support.RestClientAdapter;
import org.springframework.web.service.invoker.HttpServiceProxyFactory;

@Configuration
public class TelegramClientConfig {

    private final NotificationProperties properties;

    public TelegramClientConfig(NotificationProperties properties) {
        this.properties = properties;
    }

    @Bean
    public TelegramBotApiClient telegramClient() {
        RestClient restClient = RestClient.builder()
            .baseUrl(properties.telegram().apiBaseUrl())
            .build();
        HttpServiceProxyFactory factory = HttpServiceProxyFactory
            .builderFor(RestClientAdapter.create(restClient))
            .build();
        return factory.createClient(TelegramBotApiClient.class);
    }
}
