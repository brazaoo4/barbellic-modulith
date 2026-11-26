package com.barbellic.notification.internal.config;

import com.barbellic.notification.internal.client.TelegramBotApiClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.support.RestClientAdapter;
import org.springframework.web.service.invoker.HttpServiceProxyFactory;

import java.net.http.HttpClient;
import java.time.Duration;

@Configuration
public class TelegramClientConfig {

    private final NotificationProperties properties;

    public TelegramClientConfig(NotificationProperties properties) {
        this.properties = properties;
    }

    @Bean
    public TelegramBotApiClient telegramClient() {
        HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();
        var requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(Duration.ofSeconds(10));

        RestClient restClient = RestClient.builder()
            .baseUrl(properties.telegram().apiBaseUrl())
            .requestFactory(requestFactory)
            .build();
        HttpServiceProxyFactory factory = HttpServiceProxyFactory
            .builderFor(RestClientAdapter.create(restClient))
            .build();
        return factory.createClient(TelegramBotApiClient.class);
    }
}
