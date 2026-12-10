package com.slicko.auth.config;

import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.boot.SpringApplication;
import org.springframework.util.StringUtils;

import java.util.HashMap;
import java.util.Map;

/**
 * Makes {@code spring.mail.host} available only when {@code MAIL_HOST} is set, so that
 * Spring Boot's mail sender and mail health indicator are created conditionally.
 */
public class MailHostEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        String mailHost = environment.getProperty("MAIL_HOST");
        if (StringUtils.hasText(mailHost)) {
            Map<String, Object> properties = new HashMap<>();
            properties.put("spring.mail.host", mailHost);
            environment.getPropertySources().addFirst(new MapPropertySource("slickoMailHost", properties));
        }
    }

    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE;
    }
}