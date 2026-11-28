package com.bancocordillera.transferencias.infrastructure.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.transaction.support.TransactionTemplate;

@Configuration
public class TransactionConfiguration {
    @Bean
    public TransactionOperations transferTransaction(PlatformTransactionManager manager) {
        TransactionTemplate template=new TransactionTemplate(manager);
        template.setTimeout(5);
        return template;
    }
}
