package com.slicko.user;

import static org.assertj.core.api.Assertions.assertThat;

import com.slicko.user.entity.CustomerProfile;
import com.slicko.user.service.ProfileService;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.KafkaContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

@Testcontainers
@SpringBootTest
class UserKafkaIntegrationTest {

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("user_db")
            .withUsername("postgres")
            .withPassword("postgres")
            .withStartupTimeout(java.time.Duration.ofMinutes(3));

    @Container
    static KafkaContainer kafka = new KafkaContainer(DockerImageName.parse("confluentinc/cp-kafka:7.6.0"))
            .withStartupTimeout(java.time.Duration.ofMinutes(3));

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", postgres::getJdbcUrl);
        r.add("spring.datasource.username", postgres::getUsername);
        r.add("spring.datasource.password", postgres::getPassword);
        r.add("spring.kafka.bootstrap-servers", kafka::getBootstrapServers);
        r.add("eureka.client.enabled", () -> "false");
        r.add("spring.cloud.discovery.enabled", () -> "false");
        r.add("outbox.relay.enabled", () -> "false");
    }

    @Autowired
    ProfileService profileService;

    @Autowired
    @Qualifier("stringKafkaTemplate")
    KafkaTemplate<String, String> kafkaTemplate;

    private void sleep(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }

    private void awaitProfile(UUID authUserId, long timeoutMs) {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            try { profileService.getOwn(authUserId); return; } catch (Exception ignored) { sleep(200); }
        }
        throw new AssertionError("profile not created for " + authUserId);
    }

    private void awaitEmailVerified(UUID authUserId, long timeoutMs) {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            try { if (profileService.getOwn(authUserId).isEmailVerified()) return; } catch (Exception ignored) { }
            sleep(200);
        }
        throw new AssertionError("email not verified for " + authUserId);
    }

    @Test
    void kafkaRegistrationCreatesProfile() throws Exception {
        UUID authUserId = UUID.randomUUID();
        String email = "kafka-" + UUID.randomUUID() + "@example.com";
        UUID eventId = UUID.randomUUID();
        String payload = "{\"userId\":\"" + authUserId + "\",\"email\":\"" + email + "\",\"firstName\":\"Kafka\",\"lastName\":\"User\"}";
        String event = "{\"eventId\":\"" + eventId + "\",\"eventType\":\"USER_REGISTERED\",\"payload\":" + payload + "}";
        kafkaTemplate.send("slicko.auth.user.v1", authUserId.toString(), event).get(10, TimeUnit.SECONDS);

        awaitProfile(authUserId, 10000);
        CustomerProfile p = profileService.getOwn(authUserId);
        assertThat(p.getEmail()).isEqualTo(email.toLowerCase());

        // duplicate event id is skipped
        String dup = "{\"eventId\":\"" + eventId + "\",\"eventType\":\"USER_REGISTERED\",\"payload\":" + payload + "}";
        kafkaTemplate.send("slicko.auth.user.v1", authUserId.toString(), dup).get(10, TimeUnit.SECONDS);
        sleep(1000);

        // email verified
        UUID evId = UUID.randomUUID();
        String evEvent = "{\"eventId\":\"" + evId + "\",\"eventType\":\"USER_EMAIL_VERIFIED\",\"payload\":{\"userId\":\"" + authUserId + "\"}}";
        kafkaTemplate.send("slicko.auth.user.v1", authUserId.toString(), evEvent).get(10, TimeUnit.SECONDS);
        awaitEmailVerified(authUserId, 10000);
        assertThat(profileService.getOwn(authUserId).isEmailVerified()).isTrue();
    }
}
