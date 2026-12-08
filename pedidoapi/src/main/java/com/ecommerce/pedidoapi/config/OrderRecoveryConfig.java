package com.ecommerce.pedidoapi.config;

import com.ecommerce.pedidoapi.repository.PedidoRepository;
import com.ecommerce.pedidoapi.service.impl.OrderWorkflow;
import com.ecommerce.pedidoapi.service.impl.OrderRecoveryWorker;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import java.time.Clock;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "ecommerce.order-recovery.enabled", havingValue = "true")
@EnableScheduling
public class OrderRecoveryConfig {
    @Bean
    OrderRecoveryWorker orderRecoveryWorker(PedidoRepository orders, OrderWorkflow workflow, MeterRegistry registry,
            @Value("${ecommerce.order-recovery.batch-size:10}") int batchSize,
            @Value("${ecommerce.order-recovery.stale-seconds:120}") long staleSeconds,
            @Value("${ecommerce.order-recovery.retry-seconds:60}") long retrySeconds,
            @Value("${ecommerce.order-recovery.delay-ms:60000}") long delayMs) {
        if (delayMs < 1000 || delayMs > 86400000)
            throw new IllegalArgumentException("Invalid recovery delay");
        return new OrderRecoveryWorker(orders,workflow,Clock.systemUTC(),batchSize,staleSeconds,retrySeconds,registry);
    }
}
