package com.slicko.notification.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Enables the retry scheduler and the outbox relay. */
@Configuration
@EnableScheduling
public class SchedulingConfig {}
