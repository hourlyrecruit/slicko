package com.slicko.cart;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.openfeign.EnableFeignClients;

@SpringBootApplication(scanBasePackages = {"com.slicko.cart"})
@EnableFeignClients(basePackages = "com.slicko.cart.client")
public class CartApplication {
    public static void main(String[] args) { SpringApplication.run(CartApplication.class, args); }
}
