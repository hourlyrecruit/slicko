package com.slicko.shipping;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication(scanBasePackages = {"com.slicko.shipping"})
@EnableScheduling
public class ShippingApplication {
    public static void main(String[] args) { SpringApplication.run(ShippingApplication.class, args); }
}
