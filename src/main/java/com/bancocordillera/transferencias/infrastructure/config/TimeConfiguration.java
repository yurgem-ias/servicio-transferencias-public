package com.bancocordillera.transferencias.infrastructure.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.ZoneId;

@Configuration
public class TimeConfiguration {
    @Bean
    public Clock bankingClock() {
        return Clock.system(ZoneId.of("America/Bogota"));
    }
}
