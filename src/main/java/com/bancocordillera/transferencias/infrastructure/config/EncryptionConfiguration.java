package com.bancocordillera.transferencias.infrastructure.config;

import com.bancocordillera.transferencias.infrastructure.adapter.out.persistence.EncryptedStringConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

@Configuration
public class EncryptionConfiguration {
    @Bean
    public EncryptedStringConverter encryptedStringConverter(Environment environment) {
        EncryptedStringConverter converter=new EncryptedStringConverter(environment);
        converter.validateConfiguration();
        return converter;
    }
}
