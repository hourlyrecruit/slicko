package com.slicko.notification.config;

import com.slicko.common.event.Topics;
import org.apache.kafka.common.TopicPartition;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

/** Consumer failure handling: bounded retries, then <topic>.dlt (kafka-events.md: retry then DLT). */
@Configuration
public class KafkaConfig {
    @Bean
    DefaultErrorHandler kafkaErrorHandler(KafkaTemplate<String, String> template,
                                          @Value("${slicko.kafka.retry-attempts:3}") long attempts,
                                          @Value("${slicko.kafka.retry-interval-ms:1000}") long intervalMs) {
        DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(template,
                (record, ex) -> new TopicPartition(Topics.dlt(record.topic()), -1));
        return new DefaultErrorHandler(recoverer, new FixedBackOff(intervalMs, attempts));
    }
}
