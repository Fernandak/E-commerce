package com.ecommerce.pedidoapi.config;

import com.ecommerce.pedidoapi.repository.PedidoRepository;
import com.ecommerce.pedidoapi.service.impl.OrderRecoveryWorker;
import com.ecommerce.pedidoapi.service.impl.OrderWorkflow;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.any;

class OrderRecoveryConfigTest {
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(OrderRecoveryConfig.class)
            .withBean(MeterRegistry.class,SimpleMeterRegistry::new)
            .withBean(PedidoRepository.class,()->mock(PedidoRepository.class))
            .withBean(OrderWorkflow.class,()->mock(OrderWorkflow.class));

    @Test void disabledByDefault() {
        runner.run(context -> assertThat(context).doesNotHaveBean(OrderRecoveryWorker.class));
    }
    @Test void optInCreatesWorker() {
        runner.withPropertyValues("ecommerce.order-recovery.enabled=true")
                .run(context -> assertThat(context).hasSingleBean(OrderRecoveryWorker.class));
    }
    @Test void scanFailureHasBoundedMetricWithoutExceptionDetails() {
        runner.withPropertyValues("ecommerce.order-recovery.enabled=true")
                .run(context -> {
                    var orders = context.getBean(PedidoRepository.class);
                    when(orders.recoveryCandidates(any(),any(),any())).thenThrow(new IllegalStateException("synthetic scan error"));
                    context.getBean(OrderRecoveryWorker.class).runBatch();
                    var registry = context.getBean(MeterRegistry.class);
                    assertThat(registry.get("order.recovery.scan.failures").counter().count()).isEqualTo(1.0);
                    assertThat(registry.get("order.recovery.outcomes").tag("outcome","completed").counter().count()).isZero();
                });
    }
    @Test void unsafeLimitsFailStartup() {
        runner.withPropertyValues("ecommerce.order-recovery.enabled=true","ecommerce.order-recovery.batch-size=101")
                .run(context -> assertThat(context).hasFailed());
    }
}
