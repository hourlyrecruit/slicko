package com.slicko.order.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Duration;

@Configuration
public class DownstreamClientConfig {

    private RestClient createClient(
        String baseUrl,
        Duration readTimeout
    ) {
        SimpleClientHttpRequestFactory factory =
            new SimpleClientHttpRequestFactory();

        factory.setConnectTimeout(Duration.ofSeconds(1));
        factory.setReadTimeout(readTimeout);

        return RestClient.builder()
            .baseUrl(baseUrl)
            .requestFactory(factory)
            .build();
    }

    @Bean
    public RestClient authRestClient(ServiceProperties properties) {
        return createClient(
            properties.auth().baseUrl(),
            Duration.ofSeconds(3)
        );
    }

    @Bean
    public RestClient userRestClient(ServiceProperties properties) {
        return createClient(
            properties.user().baseUrl(),
            Duration.ofSeconds(3)
        );
    }

    @Bean
    public RestClient catalogRestClient(ServiceProperties properties) {
        return createClient(
            properties.catalog().baseUrl(),
            Duration.ofSeconds(3)
        );
    }

    @Bean
    public RestClient sellerRestClient(ServiceProperties properties) {
        return createClient(
            properties.seller().baseUrl(),
            Duration.ofSeconds(3)
        );
    }

    @Bean
    public RestClient inventoryRestClient(ServiceProperties properties) {
        return createClient(
            properties.inventory().baseUrl(),
            Duration.ofSeconds(5)
        );
    }

    @Bean
    public RestClient paymentRestClient(ServiceProperties properties) {
        return createClient(
            properties.payment().baseUrl(),
            Duration.ofSeconds(8)
        );
    }
}
