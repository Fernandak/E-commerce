package com.ecommerce.pedidoapi.config;

import org.springdoc.core.models.GroupedOpenApi;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;


@Configuration
public class SpringFoxConfig {
    @Bean
    public GroupedOpenApi publicApi() {
        return GroupedOpenApi.builder()
                .group("pedidoapi")
                .packagesToScan("com.ecommerce.pedidoapi.controller")
                .build();
    }

}
