package com.slicko.payment;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.env.Environment;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.stereotype.Component;

@SpringBootApplication(scanBasePackages = {"com.slicko.payment"})
@EnableScheduling
@ConfigurationPropertiesScan
public class PaymentApplication {

    public static void main(String[] args) {
        SpringApplication.run(PaymentApplication.class, args);
    }

    /**
     * The stub payment gateway moves no money and has fixed local secrets.
     * Refuse to start if it is turned on under a production profile.
     */
    @Component
    static class StubModeGuard {
        private final Environment environment;
        private final String gatewayMode;

        StubModeGuard(Environment environment,
                      @Value("${slicko.payment.gateway-mode:razorpay}") String gatewayMode) {
            this.environment = environment;
            this.gatewayMode = gatewayMode;
        }

        @EventListener(ApplicationReadyEvent.class)
        void check() {
            if (!"stub".equalsIgnoreCase(gatewayMode)) return;
            for (String profile : environment.getActiveProfiles()) {
                if ("prod".equalsIgnoreCase(profile) || "production".equalsIgnoreCase(profile)) {
                    throw new IllegalStateException(
                        "Stub payment mode must not run under the prod or production profile");
                }
            }
        }
    }
}
