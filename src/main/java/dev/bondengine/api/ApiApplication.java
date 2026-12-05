package dev.bondengine.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.bondengine.engine.BondEngine;
import dev.bondengine.io.Json;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

/** Spring Boot is confined to this package; the engine below it has no framework dependency. */
@SpringBootApplication
public class ApiApplication {

    public static void main(String[] args) {
        SpringApplication.run(ApiApplication.class, args);
    }

    @Bean
    BondEngine bondEngine() { return new BondEngine(); }

    /** Same JSON policy as the CLI: BigDecimal as plain strings, ISO dates. */
    @Bean
    ObjectMapper objectMapper() { return Json.MAPPER.copy(); }
}
