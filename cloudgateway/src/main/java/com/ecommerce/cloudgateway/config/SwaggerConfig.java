
package com.ecommerce.cloudgateway.config;

import java.util.Objects;
import java.time.Duration;
import org.springframework.beans.factory.ObjectProvider;

import org.springdoc.core.properties.SwaggerUiConfigParameters;
import org.springframework.boot.CommandLineRunner;
import org.springframework.cloud.gateway.route.RouteDefinition;
import org.springframework.cloud.gateway.route.RouteDefinitionLocator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class SwaggerConfig {

	@Bean
	public CommandLineRunner openApiGroups(RouteDefinitionLocator locator,
			ObjectProvider<SwaggerUiConfigParameters> swaggerUiProvider) {
		return args -> {
            SwaggerUiConfigParameters swaggerUiParameters = swaggerUiProvider.getIfAvailable();
            if (swaggerUiParameters == null) return;
            Objects.requireNonNull(locator.getRouteDefinitions().collectList().block(Duration.ofSeconds(10))).stream()
				.map(RouteDefinition::getId).filter(id -> id.matches(".*-pedidoapi"))
				.map(id -> id.replace("-pedidoapi", "")).forEach(swaggerUiParameters::addGroup);
        };
	}
}
