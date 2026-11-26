package com.barbellic.ingestion.internal.config;

import com.barbellic.ingestion.internal.client.HevyApiClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.support.RestClientAdapter;
import org.springframework.web.service.invoker.HttpServiceProxyFactory;

@Configuration
public class HevyClientConfig {

    @Bean
    public HevyApiClient hevyApiClient() {
        RestClient restClient = RestClient.builder()
            .baseUrl("https://api.hevyapp.com")
            .build();
        HttpServiceProxyFactory factory = HttpServiceProxyFactory
            .builderFor(RestClientAdapter.create(restClient))
            .build();
        return factory.createClient(HevyApiClient.class);
    }
}
