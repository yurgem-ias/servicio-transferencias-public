package com.bancocordillera.transferencias;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class ServicioTransferenciasApplication {
    public static void main(String[] args) {
        SpringApplication.run(ServicioTransferenciasApplication.class, args);
    }
}
