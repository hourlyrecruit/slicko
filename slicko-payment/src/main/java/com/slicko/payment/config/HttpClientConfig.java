package com.slicko.payment.config;

import java.time.Duration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Primary;
import org.springframework.web.client.RestClient;
import org.springframework.http.client.SimpleClientHttpRequestFactory;

@Configuration
public class HttpClientConfig {
    @Bean
    @Qualifier("razorpayRestClient")
    RestClient razorpayRestClient(PaymentProperties properties) {
        return create(properties.razorpay().baseUrl(), Duration.ofSeconds(2), Duration.ofSeconds(10));
    }

    @Bean
    @Qualifier("orderServiceRestClient")
    RestClient orderServiceRestClient(PaymentProperties properties) {
        return create(properties.orderService().baseUrl(), Duration.ofSeconds(1), Duration.ofSeconds(4));
    }

    private RestClient create(String baseUrl, Duration connectTimeout, Duration readTimeout) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(connectTimeout);
        factory.setReadTimeout(readTimeout);
        return RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
    }
}
