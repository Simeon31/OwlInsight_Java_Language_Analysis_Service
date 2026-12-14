package com.owlinsight.owlinsight_java_language_service.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/**
 * The application's time source. Services take a {@link Clock} instead of calling {@code Instant.now()},
 * so tests can pass a fixed clock.
 */
@Configuration
public class ClockConfig {
    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
